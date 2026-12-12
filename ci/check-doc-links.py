"""Check repository documentation navigation without reading private evidence or using the network."""
from collections import Counter
from pathlib import Path
import re
import subprocess
import unicodedata
import urllib.parse


def prose(text, inline=True):
    lines, fence = [], None
    for line in text.splitlines():
        match = re.match(r'^\s*(`{3,}|~{3,})', line)
        if match:
            marker = match[1][0]
            if fence is None:
                fence = marker
            elif fence == marker:
                fence = None
            lines.append('')
        else:
            lines.append('' if fence else re.sub(r'(`+).*?\1', '', line) if inline else line)
    return '\n'.join(lines)


def headings(text):
    identifiers, seen = set(), Counter()
    for line in prose(text, inline=False).splitlines():
        match = re.match(r'^#{1,6}\s+(.+?)\s*#*\s*$', line)
        if not match:
            continue
        label = re.sub(r'<[^>]+>', '', match[1]).lower()
        label = re.sub(r'\[([^\]]+)\]\([^)]+\)', r'\1', label)
        slug = ''.join(c for c in label if c in '-_' or c.isspace() or unicodedata.category(c)[0] not in 'PS').replace(' ', '-')
        count = seen[slug]
        seen[slug] += 1
        identifiers.add(slug + ('-'+str(count) if count else ''))
    identifiers.update(re.findall(r'<a\s+(?:id|name)=["\']([^"\']+)', text, re.I))
    return identifiers


def link_targets(text):
    source = prose(text)
    patterns = (r'\]\(([^)\n]+)\)', r'(?m)^\s*\[[^\]]+\]:\s*(\S+)', r'(?:href|src)=["\']([^"\']+)["\']')
    for pattern in patterns:
        for match in re.finditer(pattern, source):
            value = match[1].strip()
            if value.startswith('<') and '>' in value:
                value = value[1:value.index('>')]
            else:
                value = value.split()[0] if value else ''
            yield source[:match.start()].count('\n')+1, value


def check_links(root, paths):
    root = Path(root).resolve()
    published = set(paths)
    directories = {str(parent).replace('\\', '/') for name in published for parent in Path(name).parents}
    errors, checked, anchors = [], 0, {}
    for name in sorted(published):
        if not name.endswith(('.md', '.txt')):
            continue
        text = (root/name).read_text(encoding='utf-8')
        for line, value in link_targets(text):
            if not value or value.startswith('//'):
                continue
            scheme = re.match(r'^([a-zA-Z][\w+.-]*):', value)
            if scheme and scheme[1].lower() != 'file':
                continue
            if scheme or value.startswith('${'):
                errors.append((name, line, value, 'host-local reference must be code, not a public hyperlink'))
                continue
            parts = urllib.parse.urlsplit(value)
            target = (root/Path(name).parent/urllib.parse.unquote(parts.path)).resolve() if parts.path else root/name
            checked += 1
            if not target.is_relative_to(root):
                errors.append((name, line, value, 'target escapes repository'))
                continue
            canonical = target.relative_to(root).as_posix()
            if canonical not in published and canonical not in directories:
                errors.append((name, line, value, 'target is not published in Git'))
                continue
            if parts.fragment:
                if canonical in directories:
                    canonical = canonical.rstrip('/')+'/README.md'
                if canonical.endswith('.md') and canonical in published:
                    if canonical not in anchors:
                        anchors[canonical] = headings((root/canonical).read_text(encoding='utf-8'))
                    fragment = urllib.parse.unquote(parts.fragment)
                    if fragment not in anchors[canonical]:
                        errors.append((name, line, value, 'heading anchor not found'))
    return checked, errors


def main():
    root = Path(__file__).resolve().parent.parent
    result = subprocess.run(['git', '-C', str(root), 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], capture_output=True, check=True)
    paths = list(filter(None, result.stdout.decode().split('\0')))
    checked, errors = check_links(root, paths)
    for name, line, value, reason in errors[:50]:
        print(f'{name}:{line}: {reason}: {value}')
    print(f'Documentation links: {checked} checked; {len(errors)} unresolved')
    return 1 if errors else 0


if __name__ == '__main__':
    raise SystemExit(main())
