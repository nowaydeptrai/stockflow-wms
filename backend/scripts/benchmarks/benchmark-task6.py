"""Measure Inventory SQL on a disposable PostgreSQL instance migrated through V27."""
import json
import math
import re
import statistics
import subprocess
import time
import uuid
from decimal import Decimal
from pathlib import Path

BACKEND = Path(__file__).resolve().parents[2]
CONTAINER = "stockflow-inventory-bench-" + uuid.uuid4().hex[:10]
WARMUP = 5
SAMPLES = 40

SEED = """
insert into users(username,password_hash) values ('benchmark','unused');
insert into units(code,name) values ('EA','Each');
insert into products(sku,name,base_unit_id,track_batch)
select 'P'||p,'Product '||p,1,true from generate_series(1,100) p;
insert into warehouses(code,name) select 'W'||w,'Warehouse '||w from generate_series(1,20) w;
insert into locations(warehouse_id,code,name)
select w,'L'||l,'Location '||l from generate_series(1,20) w cross join generate_series(1,5) l;
insert into batches(product_id,batch_number) select id,'LOT' from products;
insert into stock_balances(warehouse_id,location_id,product_id,batch_id,quantity_on_hand,quantity_reserved)
select l.warehouse_id,l.id,b.product_id,b.id,4,case when l.warehouse_id<=2 then 1 else 0 end
from locations l cross join batches b;
insert into stock_movements(warehouse_id,location_id,product_id,batch_id,posting_key,ref_type,ref_id,
  ref_line_id,movement_type,quantity,unit_cost,created_by,created_at)
select warehouse_id,location_id,product_id,batch_id,'bench-'||id||'-'||n,'GOODS_RECEIPT',id,n,
  'RECEIPT',1,50000,1,timestamptz '2026-01-01 00:00:00Z'+n*interval '1 hour'
from stock_balances cross join generate_series(1,4) n;
insert into inventory_valuation_currency(currency) values ('VND');
insert into inventory_valuations(warehouse_id,product_id,currency,physical_quantity,inventory_value)
select warehouse_id,product_id,'VND',sum(quantity_on_hand),sum(quantity_on_hand)*50000
from stock_balances group by warehouse_id,product_id;
insert into stock_posting_evidence(movement_id,original_quantity,original_unit_id,base_unit_id,
  factor,direction,currency,value_delta)
select id,quantity,1,1,1,'IDENTITY','VND',50000 from stock_movements;
insert into customers(code,name) values ('BENCH','Benchmark');
insert into sales_orders(code,customer_id) values ('BENCH',1);
insert into sales_order_items(sales_order_id,product_id,quantity,unit_price)
select 1,product_id,1,0 from stock_balances where warehouse_id<=2 order by id;
insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity)
select id,row_number() over(order by id),product_id,1 from stock_balances where warehouse_id<=2;
insert into stock_reservation_operations(operation_id,reservation_id,action,actor_id)
select md5(id::text)::uuid,id,'CREATE',1 from stock_reservations;
vacuum analyze;
"""

LEDGER_SCOPE = "product_id=25 and warehouse_id in (1,2,3,4)"
CASES = {
    "balance page": """select id,warehouse_id,location_id,product_id,batch_id,quantity_on_hand,quantity_reserved
        from stock_balances where warehouse_id in (1,2,3,4)
        order by warehouse_id,location_id,product_id,batch_id nulls first,id limit 20 offset 100""",
    "balance detail": "select * from stock_balances where id=25 and warehouse_id in (1,2,3,4)",
    "availability aggregate": f"""select warehouse_id,sum(quantity_on_hand),sum(quantity_reserved)
        from stock_balances where {LEDGER_SCOPE} group by warehouse_id order by warehouse_id""",
    "batch page": """select b.* from batches b where exists
        (select 1 from stock_balances s where s.batch_id=b.id and s.warehouse_id in (1,2,3,4))
        order by batch_number,id limit 20""",
    "batch detail": """select b.* from batches b where b.id=25 and exists
        (select 1 from stock_balances s where s.batch_id=b.id and s.warehouse_id in (1,2,3,4))""",
    "movement page": f"""select m.id,m.quantity,e.factor,r.movement_id from
        (select id,quantity,created_at from stock_movements where {LEDGER_SCOPE}
        and created_at>=timestamptz '2026-01-01 00:00:00Z'
        and created_at<timestamptz '2026-01-01 05:00:00Z'
        order by created_at desc,id desc limit 20) m
        left join stock_posting_evidence e on e.movement_id=m.id
        left join stock_reservation_operations r on r.movement_id=m.id order by m.created_at desc,m.id desc""",
    "movement detail": """select m.id,m.quantity,e.factor from stock_movements m
        left join stock_posting_evidence e on e.movement_id=m.id
        where m.id=25 and m.warehouse_id in (1,2,3,4)""",
    "movement count": f"select count(*) from stock_movements where {LEDGER_SCOPE}",
    "movement source lookup": """select id from stock_movements where warehouse_id in (1,2,3,4)
        and ref_type='GOODS_RECEIPT' and ref_id=25 and ref_line_id=1 and movement_type='RECEIPT'""",
    "valuation page": """select * from inventory_valuations where warehouse_id in (1,2,3,4)
        order by warehouse_id,product_id limit 20 offset 100""",
    "valuation count": "select count(*) from inventory_valuations where warehouse_id in (1,2,3,4)",
    "reservation reconciliation": """select b.quantity_reserved,coalesce(sum(r.quantity),0)
        from stock_balances b left join stock_reservations r on r.stock_balance_id=b.id and r.status='ACTIVE'
        where b.id=25 and b.warehouse_id=1 group by b.id""",
    "quantity and value reconciliation": """with ledger as (
        select sum(m.quantity) as quantity,sum(e.value_delta) as value,
          count(*) filter (where e.movement_id is null) as missing
        from stock_movements m left join stock_posting_evidence e on e.movement_id=m.id
        where m.warehouse_id=1 and m.product_id=25)
        select (select sum(quantity_on_hand) from stock_balances where warehouse_id=1 and product_id=25),
          v.physical_quantity,v.inventory_value,ledger.quantity,ledger.value,ledger.missing
        from ledger left join inventory_valuations v on v.warehouse_id=1 and v.product_id=25""",
}


def docker(*args, data=None):
    return subprocess.run(["docker", *args], input=data, text=True, encoding="utf-8",
                          capture_output=True, check=True, timeout=90).stdout


def sql(statement):
    return docker("exec", "-i", CONTAINER, "psql", "-X", "-qAt", "-v", "ON_ERROR_STOP=1",
                  "-U", "postgres", data=statement)


def measure(query):
    explain = f"explain (analyze,buffers,format json) {query};\n"
    output = sql(explain * (WARMUP + SAMPLES))
    decoder = json.JSONDecoder()
    plans = []
    while output.strip():
        output = output.lstrip()
        plan, end = decoder.raw_decode(output)
        plans.append(plan[0])
        output = output[end:]
    if len(plans) != WARMUP + SAMPLES:
        raise RuntimeError("Unexpected number of PostgreSQL samples")
    times = sorted(plan["Execution Time"] for plan in plans[WARMUP:])
    return {"min_ms": times[0], "mean_ms": statistics.mean(times), "p50_ms": statistics.median(times),
            "p95_ms": times[math.ceil(.95 * SAMPLES) - 1], "p99_ms": times[math.ceil(.99 * SAMPLES) - 1],
            "max_ms": times[-1], "example_plan": plans[-1]}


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
        reconciled = sql(CASES["quantity and value reconciliation"] + ";").strip().split("|")
        if list(map(Decimal, reconciled)) != [20, 20, 1000000, 20, 1000000, 0]:
            raise RuntimeError("Benchmark fixture does not reconcile")
        counts = {table: int(sql(f"select count(*) from {table};")) for table in (
            "warehouses", "locations", "batches", "stock_balances", "stock_reservations",
            "stock_movements", "stock_posting_evidence", "stock_reservation_operations", "inventory_valuations")}
        result = {"postgres": sql("show server_version;").strip(), "counts": counts,
                  "warmup_per_case": WARMUP, "samples_per_case": SAMPLES,
                  "cases": {name: measure(query) for name, query in CASES.items()}}
        report = BACKEND / "logs/benchmark-task6.json"
        report.parent.mkdir(exist_ok=True)
        report.write_text(json.dumps(result, indent=2), encoding="utf-8")
        print(report)
    finally:
        docker("stop", CONTAINER)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.stderr.strip() or str(error)) from None
