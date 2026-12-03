"""Measure purchasing reads against a disposable V31 PostgreSQL database."""
import json
import re
import runpy
import subprocess
import time
from pathlib import Path

shared = runpy.run_path(str(Path(__file__).with_name("benchmark-task6.py")))
BACKEND = shared["BACKEND"]
CONTAINER = shared["CONTAINER"].replace("inventory", "purchasing")
docker, sql, measure = (shared[key] for key in ("docker", "sql", "measure"))
sql.__globals__["CONTAINER"] = CONTAINER

SEED = """
insert into users(username,password_hash) values ('purchase-benchmark','unused');
insert into units(code,name) values ('EA','Each');
insert into warehouses(code,name) select 'W'||n,'Warehouse '||n from generate_series(1,16) n;
insert into locations(code,name,warehouse_id) select 'R','Receiving',id from warehouses order by id;
insert into suppliers(code,name) select 'S'||n,'Supplier '||n from generate_series(1,32) n;
insert into products(sku,name,base_unit_id)
select 'P'||n,'Product '||n,1 from generate_series(1,64) n;
insert into purchase_orders(code,supplier_id,warehouse_id,currency)
select 'PO-'||n,1+(n-1)%32,1+(n-1)%16,'VND' from generate_series(1,8000) n order by n;
insert into purchase_order_items(purchase_order_id,product_id,quantity,unit_cost,order_unit_id,base_unit_id,
    conversion_factor,conversion_direction,base_quantity)
select o.id,1+(o.id+l-2)%64,60,100+l,1,1,1,'IDENTITY',60
from purchase_orders o cross join generate_series(1,4) l;
update purchase_orders set status='PENDING_APPROVAL' where id<=6000;
update purchase_orders set status='CONFIRMED' where id<=6000;
insert into goods_receipts(code,purchase_order_id,supplier_id,warehouse_id,currency)
select 'GR-'||o.id||'-'||n,o.id,o.supplier_id,o.warehouse_id,'VND'
from purchase_orders o cross join lateral generate_series(1,case when o.id=1 then 60 else 2 end) n
where o.id<=6000 order by o.id,n;
insert into goods_receipt_items(goods_receipt_id,purchase_order_id,purchase_order_item_id,warehouse_id,
    location_id,product_id,quantity,unit_cost,entered_quantity,entered_unit_id,base_unit_id,
    conversion_factor,conversion_direction)
select r.id,r.purchase_order_id,p.id,r.warehouse_id,l.id,p.product_id,
    case when r.purchase_order_id=1 then 1 else 30 end,p.unit_cost,
    case when r.purchase_order_id=1 then 1 else 30 end,1,1,1,'IDENTITY'
from goods_receipts r join purchase_order_items p on p.purchase_order_id=r.purchase_order_id
join locations l on l.warehouse_id=r.warehouse_id;
update goods_receipts set status='PENDING_APPROVAL' where purchase_order_id<=4800;
update goods_receipts set status='CONFIRMED' where purchase_order_id<=4800;
update goods_receipts set status='COMPLETED',version=3 where purchase_order_id<=4800;
update purchase_orders set status='COMPLETED' where id<=4800;
insert into inventory_valuation_currency(currency) values ('VND');
insert into stock_movements(warehouse_id,location_id,product_id,posting_key,ref_type,ref_id,
    ref_line_id,movement_type,quantity,unit_cost,created_by)
select i.warehouse_id,i.location_id,i.product_id,'GOODS_RECEIPT:'||r.id||':'||i.id||':RECEIPT',
    'GOODS_RECEIPT',r.id,i.id,'RECEIPT',i.quantity,i.unit_cost,1
from goods_receipt_items i join goods_receipts r on r.id=i.goods_receipt_id where r.status='COMPLETED';
insert into stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
    factor,direction,currency,value_delta)
select id,quantity,1,1,1,'IDENTITY','VND',quantity*unit_cost from stock_movements;
insert into goods_receipt_posting_operations(receipt_id,operation_uuid,admitted_version,canonical_version,
    request_sha256,context_sha256,posted_at,posted_version,original_result)
select ref_id,md5(ref_id::text)::uuid,2,1,decode(repeat('00',32),'hex'),decode(repeat('00',32),'hex'),
    now(),3,jsonb_build_object('fulfillment',jsonb_build_object('status','COMPLETED'),'movements',
    jsonb_agg(jsonb_build_object('receiptLineId',ref_line_id,'movementId',id) order by ref_line_id))
from stock_movements group by ref_id;
insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand)
select warehouse_id,location_id,product_id,sum(quantity) from stock_movements group by 1,2,3;
insert into inventory_valuations(warehouse_id,product_id,currency,physical_quantity,inventory_value)
select warehouse_id,product_id,'VND',sum(quantity),sum(quantity*unit_cost) from stock_movements group by 1,2;
vacuum analyze;
"""


def block(source, delimiter):
    return source.split(delimiter, 1)[1].split('"""', 1)[0]


def queries():
    src = BACKEND / "src/main/java/com/nguyentandung/stockflow/wms"
    po_source = (src / "purchasing/infrastructure/PurchaseOrderDraftStore.java").read_text(encoding="utf-8")
    po = block(po_source, 'SCOPED = """').replace(":scope", "1,2")
    store = (src / "receiving/infrastructure/GoodsReceiptStore.java").read_text(encoding="utf-8")
    receipt = block(store, 'SCOPED = """').replace(":scope", "1,2")
    history = block(store, 'HISTORY = """').replace(":order", "1").replace(":requireOperation", "true")
    reconcile = block(store.split("public List<Reconciled> reconcile", 1)[1],
                      'jdbc.sql(HISTORY + """').replace(":financial", "true")
    trace_where = " FROM history WHERE warehouse_id=1 AND receipt_id IS NOT NULL"
    return {
        "po scoped count": "select count(*) " + po,
        "po scoped supplier page": "select o.* " + po + " and o.supplier_id=1 order by o.created_at desc,o.id limit 20 offset 100",
        "po detail header": "select o.* " + po + " and o.id=1",
        "po detail lines": "select * from purchase_order_items where purchase_order_id=1 order by id",
        "receipt scoped count": "select count(*) " + receipt,
        "receipt scoped page": "select r.* " + receipt + " order by r.created_at desc,r.id limit 20 offset 100",
        "receipt detail header": "select r.* " + receipt + " and r.id=1",
        "receipt detail lines": """select i.*, b.expires_on is not null as expiry from goods_receipt_items i
            left join batches b on b.id=i.batch_id where i.goods_receipt_id=1 order by i.id""",
        "fulfillment aggregate": history + reconcile,
        "trace count": history + "select count(*)" + trace_where,
        "trace page": history + """select source,receipt_id,receipt_line_id,quantity,quantity_status,
            movement_id,financial_status,case when quantity_status='VERIFIED' and financial_status='VERIFIED'
            then value_delta end""" + trace_where +
            " order by source nulls last,receipt_id,receipt_line_id nulls last,movement_id nulls last limit 20 offset 100",
    }


def main():
    docker("run", "--rm", "-d", "--pull=never", "--name", CONTAINER, "--network", "none",
           "-e", "POSTGRES_HOST_AUTH_METHOD=trust", "postgres:16")
    try:
        for _ in range(40):
            try:
                docker("exec", CONTAINER, "pg_isready", "-h", "127.0.0.1", "-U", "postgres")
                break
            except subprocess.CalledProcessError:
                time.sleep(0.5)
        else:
            raise RuntimeError("Disposable PostgreSQL did not start")
        migrations = BACKEND / "src/main/resources/db/migration"
        for path in sorted(migrations.glob("V*.sql"), key=lambda file: int(re.match(r"V(\d+)", file.name)[1])):
            sql("BEGIN;\n" + path.read_text(encoding="utf-8-sig") + "\nCOMMIT;")
        sql(SEED)
        cases = queries()
        rows = [row.split("|") for row in sql(cases["fulfillment aggregate"]).strip().splitlines()]
        if len(rows) != 4 or any(float(row[1]) != 60 or row[2] != "0" or row[5] != "0" for row in rows):
            raise RuntimeError(f"Purchasing benchmark history does not reconcile: {rows[:4]}")
        tables = ("warehouses", "purchase_orders", "purchase_order_items", "goods_receipts", "goods_receipt_items",
                  "stock_balances", "inventory_valuations", "stock_movements", "stock_posting_evidence",
                  "goods_receipt_posting_operations")
        result = {
            "postgres": sql("show server_version").strip(),
            "counts": {table: int(sql(f"select count(*) from {table}")) for table in tables},
            "warmup_per_case": shared["WARMUP"], "samples_per_case": shared["SAMPLES"],
            "cases": {name: measure(query) for name, query in cases.items()},
        }
        report = BACKEND / "logs/task7-phase78-benchmark.json"
        report.write_text(json.dumps(result, indent=2), encoding="utf-8")
        print(report)
    finally:
        docker("stop", CONTAINER)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.stderr.strip() or str(error)) from None
