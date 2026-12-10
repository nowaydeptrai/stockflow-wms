"""Run the affected frontend suite once in an ignored independent workspace."""
from pathlib import Path

root=Path(__file__).resolve().parent.parent
script=root/'ci/local-verify.py'
source=script.read_text().replace("OUT=ROOT/'backend/logs/phase137'","OUT=ROOT/'backend/logs/phase139/frontend'")
start=source.index("    stages=[")
end=source.index("    result=",start)
source=source[:start]+"    stages=[('frontend',[sys.executable,'ci/pipeline.py','frontend'])]\n"+source[end:]
(root/'backend/logs/phase139/frontend').mkdir(parents=True,exist_ok=True)
exec(compile(source,str(script),'exec'),{'__file__':str(script),'__name__':'__main__'})
