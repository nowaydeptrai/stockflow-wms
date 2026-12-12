"""GUI Python entry point for scheduled demo jobs; no console for child tools.

Task Scheduler must invoke the existing pythonw.exe directly, synchronously.
The regular operations_jobs CLI and its security/status/history controls remain.
"""
import argparse
from contextlib import contextmanager
from datetime import datetime, timezone
import importlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys

WINDOWS = sys.platform == 'win32'
CREATE_NO_WINDOW = 0x08000000
CONSOLE_CONFLICTS = 0x00000010 | 0x00000008  # NEW_CONSOLE / DETACHED_PROCESS


def install_windowless_children():
    """All subprocess helpers use Popen, including run/check_output in imports."""
    if not WINDOWS or getattr(subprocess.Popen, '_stockflow_windowless', False) is True:
        return
    original = subprocess.Popen

    def windowless_popen(*args, **kwargs):
        flags = kwargs.get('creationflags', 0)
        if flags & CONSOLE_CONFLICTS:
            raise ValueError('Interactive or detached child creation is forbidden')
        kwargs['creationflags'] = flags | CREATE_NO_WINDOW
        return original(*args, **kwargs)

    windowless_popen._stockflow_windowless = True
    subprocess.Popen = windowless_popen


@contextmanager
def absent_streams():
    """pythonw has None streams; never open a console to provide them."""
    before = sys.stdout, sys.stderr
    streams = []
    try:
        for name in ('stdout', 'stderr'):
            if getattr(sys, name) is None:
                stream = open(os.devnull, 'w', encoding='utf-8')
                streams.append(stream)
                setattr(sys, name, stream)
        yield
    finally:
        sys.stdout, sys.stderr = before
        for stream in streams:
            stream.close()


def record_launcher_failure(action, error_class):
    """No exception text/arguments/config values; task exit 2 is authoritative."""
    try:
        folder = Path(__file__).resolve().parent.parent/'backend/logs'
        name = 'windowless-launcher-failure-' + secrets.token_hex(12) + '.json'
        with (folder/name).open('x', encoding='utf-8') as stream:
            json.dump({'status': 'FAIL', 'action': action,
                       'reason': 'JOB_CONFIGURATION_OR_EXECUTION_FAILED',
                       'error_class': error_class,
                       'time': datetime.now(timezone.utc).isoformat()}, stream)
    except Exception:
        pass  # No unhandled pythonw error dialog; Scheduler still receives 2.


def main(argv=None):
    install_windowless_children()
    with absent_streams():
        parser = argparse.ArgumentParser(description=__doc__)
        parser.add_argument('action', choices=['backup', 'monitor', 'watchdog'])
        parser.add_argument('--config', required=True)
        args = parser.parse_args(argv)
        try:
            jobs = importlib.import_module('operations_jobs')
            result = jobs.execute(args.action, args.config)
            return 0 if result['status'] == 'PASS' else 2
        except Exception as error:
            record_launcher_failure(args.action, type(error).__name__)
            return 2


if __name__ == '__main__':
    sys.exit(main())
