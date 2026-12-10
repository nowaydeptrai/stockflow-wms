"""One scheduled backup, verification and retention. Nonzero exit means alert.
Invoke from cron/Task Scheduler; does not install or enable a schedule.
"""
import argparse
import json
from backup import backup, protected, retain, verify


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--container', required=True)
    parser.add_argument('--storage', required=True)
    parser.add_argument('--keep', type=int, default=7)
    parser.add_argument('--database', default='stockflow')
    args = parser.parse_args()
    if args.keep < 2:
        raise SystemExit('Keep at least two completed generations')
    folder = protected(args.storage)
    lock = folder / '.scheduled-backup.lock'
    try:
        handle = lock.open('x')
    except FileExistsError:
        raise SystemExit('Backup already running or stale lock requires operator inspection')
    try:
        with handle:
            handle.write('scheduled backup in progress\n'); handle.flush()
            manifest, metrics = backup(args.container, folder, args.database)
            verify(manifest)
            retain(folder, args.keep)
            print(json.dumps(metrics))
    finally:
        lock.unlink()


if __name__ == '__main__':
    main()
