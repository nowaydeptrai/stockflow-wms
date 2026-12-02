"""Measure Task 5 SQL on disposable PostgreSQL with warm EXPLAIN ANALYZE samples."""
import importlib.util
import json
import math
import statistics
from pathlib import Path

spec = importlib.util.spec_from_file_location("phase54", Path(__file__).resolve().parents[1] / "archive/task5/benchmark-phase54.py")
phase54 = importlib.util.module_from_spec(spec)
spec.loader.exec_module(phase54)

phase54.SEED = """
insert into warehouses(code,name) select 'W'||i,'Warehouse '||i from generate_series(1,200)i;
insert into locations(warehouse_id,code,name)
select w,'L'||l,'Location '||l from generate_series(1,200)w cross join generate_series(1,100)l order by w,l;
insert into users(username,password_hash)
select 'bench'||i,'unused' from generate_series(1,100)i;
insert into user_warehouse_access(user_id,warehouse_id,assigned_by)
select u.id,w,u.id from users u cross join generate_series(1,20)w;
insert into units(code,name) values ('EA','Each');
insert into products(sku,name,base_unit_id) values ('P1','Product 1',1);
insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,quantity_reserved)
select warehouse_id,id,1,0,0 from locations where id%2=0 order by id;
insert into customers(code,name) values ('BENCH','Benchmark customer');
insert into suppliers(code,name) values ('BENCH','Benchmark supplier');
insert into sales_orders(code,customer_id) select 'SO'||i,1 from generate_series(1,10000)i;
insert into sales_order_items(sales_order_id,product_id,quantity,unit_price)
select id,1,5,0 from sales_orders order by id;
insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity,status)
select b.id,b.id,1,1,case when b.id<=500 and n=1 then 'ACTIVE' else 'RELEASED' end
from stock_balances b cross join generate_series(1,5)n;
update stock_balances set quantity_on_hand=1,quantity_reserved=1 where id between 2 and 500;
insert into goods_receipts(code,warehouse_id,supplier_id)
select 'GR'||i,1+(i%199),1 from generate_series(1,2000)i;
insert into goods_receipt_items(goods_receipt_id,warehouse_id,location_id,product_id,quantity,unit_cost)
select id,warehouse_id,1+(warehouse_id-1)*100,1,1,0 from goods_receipts;
update goods_receipts set status='CANCELLED' where id%2=0;
analyze;
"""


def measure():
    warehouse_page = " from warehouses w where w.deleted_at is null"
    location_page = " from locations l where l.deleted_at is null and l.warehouse_id=100"
    scoped = " and w.status='ACTIVE' and exists (select 1 from user_warehouse_access a where a.user_id=1 and a.warehouse_id=w.id)"
    cases = {
        "warehouse global page": "select w.*" + warehouse_page + " order by w.id limit 20",
        "warehouse scoped page": "select w.*" + warehouse_page + scoped + " order by w.id limit 20",
        "warehouse scoped count": "select count(*)" + warehouse_page + scoped,
        "warehouse detail": "select w.*" + warehouse_page + " and w.id=100",
        "warehouse search and filter": "select w.*" + warehouse_page + " and w.status='ACTIVE' and (lower(w.code) like '%w1%' or lower(w.name) like '%1%') order by w.code,w.id limit 20 offset 20",
        "location page": "select l.*" + location_page + " order by l.id limit 20",
        "location detail": "select l.*" + location_page + " and l.id=9950",
        "location search and filter": "select l.*" + location_page + " and l.status='ACTIVE' and (lower(l.code) like '%1%' or lower(l.name) like '%1%') order by l.code,l.id limit 10 offset 10",
        "location count": "select count(*)" + location_page,
        "assignment scope": "select a.warehouse_id from user_warehouse_access a join warehouses w on w.id=a.warehouse_id where a.user_id=1 and w.status='ACTIVE' and w.deleted_at is null",
        "warehouse blocked dependency": phase54.guard("Warehouse", 1),
        "warehouse clear dependency": phase54.guard("Warehouse", 200),
        "location blocked dependency": phase54.guard("Location", 2),
        "location clear dependency": phase54.guard("Location", 20000),
        "active reservation hit": "select exists(select 1 from stock_reservations r join stock_balances b on b.id=r.stock_balance_id where r.status='ACTIVE' and b.warehouse_id=1)",
        "active reservation miss": "select exists(select 1 from stock_reservations r join stock_balances b on b.id=r.stock_balance_id where r.status='ACTIVE' and b.warehouse_id=200)",
        "open receipt header": "select exists(select 1 from goods_receipts where warehouse_id=3 and status in ('DRAFT','PENDING_APPROVAL','CONFIRMED'))",
    }
    results = {}
    for label, query in cases.items():
        explain = "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + query
        lines = phase54.sql(("select (" + query + ")::text;\n") if label in {
            "warehouse blocked dependency", "warehouse clear dependency", "location blocked dependency",
            "location clear dependency", "active reservation hit", "active reservation miss", "open receipt header"
        } else query + ";")
        if label.endswith(("dependency", "hit", "miss", "header")):
            expected = "false" if "clear" in label or label.endswith("miss") else "true"
            if lines.strip() != expected:
                raise ValueError(f"{label} returned {lines.strip()}, expected {expected}")
        output = phase54.sql(("select row_to_json(t) from (" + query + ") t;\n") * 5 +
                             (explain + ";\n") * 40)
        decoder = json.JSONDecoder()
        output = output[output.index("[\n"):]
        plans = []
        while output.strip():
            plan, end = decoder.raw_decode(output.lstrip())
            plans.append(plan[0])
            output = output.lstrip()[end:]
        if len(plans) != 40:
            raise ValueError(f"{label} did not return 40 samples")
        times = sorted(plan["Execution Time"] for plan in plans)
        results[label] = {"median_ms": statistics.median(times), "p95_ms": times[math.ceil(.95*len(times))-1],
                          "samples_ms": times, "example_plan": plans[-1]}
    report = {"postgres": phase54.sql("show server_version;").strip(),
              "counts": {table: int(phase54.sql(f"select count(*) from {table};"))
                         for table in ("warehouses", "locations", "user_warehouse_access", "stock_balances",
                                       "stock_reservations", "goods_receipts", "goods_receipt_items")},
              "reservation_distribution": phase54.sql("select status,count(*) from stock_reservations group by status;").strip(),
              "results": results}
    path = phase54.ROOT / "logs/benchmark-task5.json"
    path.parent.mkdir(exist_ok=True)
    path.write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(path)


if __name__ == "__main__":
    # Reuse the disposable container/migration lifecycle while supplying this benchmark workload.
    original_sql = phase54.sql

    def run_workload(statement):
        if statement == phase54.SEED:
            original_sql(statement)
            measure()
            raise SystemExit(0)
        return original_sql(statement)

    phase54.sql = run_workload
    try:
        phase54.main()
    except phase54.subprocess.CalledProcessError as error:
        raise SystemExit(error.stderr.strip() or str(error)) from None
