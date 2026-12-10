"""Reuse the accepted publication scanner without altering Phase13.7 evidence."""
from pathlib import Path
import sys

root=Path(__file__).resolve().parent.parent
sys.path.insert(0,str(root/'ci'))
script=root/'ci/scan-working-tree.py'
source=script.read_text().replace("OUT=ROOT/'backend/logs/phase137'","OUT=ROOT/'backend/logs/phase138'")
exec(compile(source,str(script),'exec'),{'__file__':str(script),'__name__':'__main__'})
