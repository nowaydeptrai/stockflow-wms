"""Reproducible Task 4 PostgreSQL query benchmark, isolated from development data."""
import json
import re
import statistics
import subprocess
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent
IMAGE = "postgres:16"
NAME = "stockflow-task4-bench-" + uuid.uuid4().hex[:10]
QUERIES = {
    "SKU": "select p.*,c.name,u.code from products p left join categories c on c.id=p.category_id join units u on u.id=p.base_unit_id where p.sku='BENCH-5000' and p.deleted_at is null",
    "Barcode": "select b.id,p.sku,p.name,u.code from product_barcodes b join products p on p.id=b.product_id join units u on u.id=p.base_unit_id where b.barcode='00010000' and b.status='ACTIVE' and p.status='ACTIVE' and p.deleted_at is null",
    "Category tree at response cap": "select c.*,p.id parent_key from categories c left join categories p on p.id=c.parent_id where c.status='ACTIVE' and c.deleted_at is null order by c.id limit 101",
    "Product name": "select id, sku, name from products where deleted_at is null and status='ACTIVE' and lower(name) like '%42%' order by id limit 20",
    "Product category": "select id, sku, name from products where deleted_at is null and status='ACTIVE' and category_id=42 order by id limit 20",
    "Product status": "select count(*) from products where deleted_at is null and status='INACTIVE'",
    "Product deep page": "select id,sku,name from products where deleted_at is null and status='ACTIVE' order by sku,id offset 5000 limit 20",
    "Supplier search": "select id,code,name from suppliers where deleted_at is null and status='ACTIVE' and (lower(code) like '%202%' or lower(name) like '%202%' or lower(email) like '%202%' or lower(phone) like '%202%') order by id limit 20",
    "Customer search": "select id,code,name from customers where deleted_at is null and status='ACTIVE' and (lower(code) like '%202%' or lower(name) like '%202%' or lower(email) like '%202%' or lower(phone) like '%202%') order by id limit 20",
    "Conversion pair before fix": "select id,factor from unit_conversions where product_id is not distinct from cast(50 as bigint) and least(from_unit_id,to_unit_id)=1 and greatest(from_unit_id,to_unit_id)=2",
    "Conversion pair indexed": "select id,factor from unit_conversions where product_id=50 and least(from_unit_id,to_unit_id)=1 and greatest(from_unit_id,to_unit_id)=2 union all select id,factor from unit_conversions where cast(50 as bigint) is null and product_id is null and least(from_unit_id,to_unit_id)=1 and greatest(from_unit_id,to_unit_id)=2",
}
SEED = """
insert into categories(code,name,parent_id) select 'C'||i,'Category '||i,null from generate_series(1,50)i;
insert into categories(code,name,parent_id) select 'C'||i,'Category '||i,1+(i%50) from generate_series(51,500)i;
insert into units(code,name) select 'U'||i,'Unit '||i from generate_series(1,100)i;
insert into products(sku,name,category_id,base_unit_id,status)
select 'BENCH-'||i,'Product '||i,1+(i%500),1,case when i%10=1 then 'INACTIVE' else 'ACTIVE' end from generate_series(1,10000)i;
insert into product_barcodes(product_id,barcode) select 1+((i-1)%10000),lpad(i::text,8,'0') from generate_series(1,20000)i;
insert into suppliers(code,name,email,phone) select 'S'||i,'Supplier '||i,'s'||i||'@example.test','090'||i from generate_series(1,1000)i;
insert into customers(code,name,email,phone) select 'C'||i,'Customer '||i,'c'||i||'@example.test','+84 90'||i from generate_series(1,5000)i;
insert into unit_conversions(product_id,from_unit_id,to_unit_id,factor)
select i,2,1,24 from generate_series(1,500)i where i%10<>1;
analyze;
"""

def docker(*args, data=None):
    return subprocess.run(["docker", *args], input=data, text=True, encoding="utf-8",
                          capture_output=True, check=True).stdout

def sql(data):
    return docker("exec", "-i", NAME, "psql", "-X", "-qAt", "-v", "ON_ERROR_STOP=1", "-U", "postgres", data=data)

def main():
    import time
    docker("run", "-d", "--pull=never", "--name", NAME, "--network", "none",
           "-e", "POSTGRES_HOST_AUTH_METHOD=trust", IMAGE)
    try:
        for _ in range(60):
            try:
                sql("select 1;")
                # The image's initial temporary server exits before the final server starts.
                docker("exec", NAME, "pg_isready", "-h", "127.0.0.1", "-U", "postgres")
                break
            except subprocess.CalledProcessError:
                time.sleep(1)
        else:
            raise RuntimeError("Isolated PostgreSQL did not start")
        paths = sorted((ROOT / "src/main/resources/db/migration").glob("V*.sql"),
                       key=lambda path: int(re.match(r"V(\d+)", path.name)[1]))
        for path in paths:
            sql("BEGIN;\n" + path.read_text(encoding="utf-8-sig") + "\nCOMMIT;")
        sql(SEED)
        plans = {}
        rows = []
        for index, (name, query) in enumerate(QUERIES.items()):
            plan = sql("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + query + ";")
            plans[name] = json.loads(plan)
            path = f"/tmp/query-{index}.sql"
            docker("exec", "-i", NAME, "sh", "-c", f"cat > {path}", data=query + ";\n")
            for clients, measured in [(1, 200), (4, 400)]:
                if clients > 1 and name not in ("SKU", "Barcode", "Customer search"):
                    continue
                common = ["exec", "-w", "/tmp", NAME, "pgbench", "-U", "postgres", "-n", "-M", "prepared",
                          "-c", str(clients), "-j", str(clients), "-f", path]
                docker(*common, "-t", "25", "postgres")
                prefix = f"measure-{index}-{clients}"
                outcome = docker(*common, "-l", f"--log-prefix={prefix}", "-t", str(measured // clients), "postgres")
                timings = [int(line.split()[2]) / 1000 for line in
                           docker("exec", NAME, "sh", "-c", f"cat /tmp/{prefix}.*").splitlines()]
                if len(timings) != measured or not re.search(r"failed transactions: 0", outcome):
                    raise RuntimeError(f"{name}: pgbench did not complete cleanly")
                timings.sort()
                rows.append(dict(query=name, clients=clients, requests=measured, errors=0,
                                 median_ms=statistics.median(timings), p95_ms=timings[(95*measured-1)//100]))
        report = ROOT / "logs/task4-phase46-benchmark.json"
        report.parent.mkdir(exist_ok=True)
        report.write_text(json.dumps(dict(postgres=sql("show server_version;").strip(),
            counts=sql("select (select count(*) from categories),(select count(*) from units),"
                       "(select count(*) from products),(select count(*) from product_barcodes),"
                       "(select count(*) from suppliers),(select count(*) from customers),"
                       "(select count(*) from unit_conversions);").strip(), results=rows, plans=plans), indent=2),
            encoding="utf-8")
        print(report)
    finally:
        docker("rm", "-f", NAME)

if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.stderr.strip() or str(error)) from None
