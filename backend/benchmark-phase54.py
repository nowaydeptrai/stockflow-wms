"""Measure Phase 5.4 dependency queries using only a disposable PostgreSQL container."""
import json
import re
import subprocess
import time
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent
NAME = "stockflow-phase54-plans-" + uuid.uuid4().hex[:10]
REPOS = ROOT / "src/main/java/com/nguyentandung/stockflow/wms/warehouse/infrastructure"
SEED = """
insert into warehouses(code,name) select 'W'||i,'Warehouse '||i from generate_series(1,64)i;
insert into locations(warehouse_id,code,name)
select w,'L'||l,'Location '||l from generate_series(1,64)w cross join generate_series(1,8)l order by w,l;
insert into units(code,name) values ('EA','Each');
insert into products(sku,name,base_unit_id)
select 'P'||i,'Product '||i,1 from generate_series(1,20)i;
insert into stock_balances(warehouse_id,location_id,product_id,quantity_on_hand,quantity_reserved)
select l.warehouse_id,l.id,p.id,case when l.warehouse_id=64 then 0 else 2 end,
       case when (l.id-1)*20+p.id<=5000 then 1 else 0 end
from locations l cross join products p order by l.id,p.id;
insert into customers(code,name) values ('BENCH','Benchmark customer');
insert into suppliers(code,name) values ('BENCH','Benchmark supplier');
insert into sales_orders(code,customer_id) select 'SO'||i,1 from generate_series(1,250)i;
insert into sales_order_items(sales_order_id,product_id,quantity,unit_price)
select s.id,p.id,1,0 from sales_orders s cross join products p order by s.id,p.id;
insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity)
select b.id,b.id,b.product_id,1 from stock_balances b where b.id<=5000;
insert into goods_receipts(code,warehouse_id,supplier_id)
select 'GR'||i,1+(i%63),1 from generate_series(1,2000)i;
insert into goods_receipt_items(goods_receipt_id,warehouse_id,location_id,product_id,quantity,unit_cost)
select id,warehouse_id,1+(warehouse_id-1)*8,1,1,0 from goods_receipts;
analyze;
"""


def docker(*args, data=None):
    return subprocess.run(["docker", *args], input=data, text=True, encoding="utf-8",
                          capture_output=True, check=True, timeout=90).stdout


def sql(statement):
    return docker("exec", "-i", NAME, "psql", "-X", "-qAt", "-v", "ON_ERROR_STOP=1",
                  "-U", "postgres", data=statement)


def guard(resource, row_id):
    source = (REPOS / f"{resource}Repository.java").read_text(encoding="utf-8")
    match = re.search(r'(select exists \(\s+select 1 from stock_balances.*?\n\s+\))\s*"""', source, re.S)
    if not match:
        raise ValueError(f"Dependency query not found in {resource}Repository")
    return match[1].replace(":id", str(row_id))


def main():
    docker("run", "-d", "--pull=never", "--name", NAME, "--network", "none",
           "-e", "POSTGRES_HOST_AUTH_METHOD=trust", "postgres:16")
    try:
        for _ in range(60):
            try:
                docker("exec", NAME, "pg_isready", "-h", "127.0.0.1", "-U", "postgres")
                break
            except subprocess.CalledProcessError:
                time.sleep(1)
        else:
            raise RuntimeError("Disposable PostgreSQL did not start")
        migrations = ROOT / "src/main/resources/db/migration"
        for path in sorted(migrations.glob("V*.sql"), key=lambda path: int(re.match(r"V(\d+)", path.name)[1])):
            sql("BEGIN;\n" + path.read_text(encoding="utf-8-sig") + "\nCOMMIT;")
        sql(SEED)

        results = {}
        for resource, blocked, empty in (("Warehouse", 1, 64), ("Location", 1, 512)):
            for label, row_id, expected in (("blocked", blocked, "t"), ("empty", empty, "f")):
                query = guard(resource, row_id)
                warm = sql((query + ";\n") * 5).splitlines()
                if warm != [expected] * 5:
                    raise RuntimeError(f"Unexpected result for {resource} {label}")
                plan = json.loads(sql(f"EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) {query};"))[0]
                results[f"{resource} {label}"] = {"id": row_id, "result": expected, "plan": plan}
        report = ROOT / "logs/task5-phase54-dependency-plans.json"
        report.parent.mkdir(exist_ok=True)
        report.write_text(json.dumps({"postgres": sql("show server_version;").strip(),
            "counts": sql("select (select count(*) from warehouses),(select count(*) from locations),"
                          "(select count(*) from stock_balances),(select count(*) from stock_reservations),"
                          "(select count(*) from goods_receipts),(select count(*) from goods_receipt_items);").strip(),
            "cases": results}, indent=2), encoding="utf-8")
        print(report)
    finally:
        docker("rm", "-f", NAME)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.stderr.strip() or str(error)) from None
