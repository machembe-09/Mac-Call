# Hubadili mipangilio ya Mac Home kwenye emulator (jaribio tu): prefs.py faili jina=thamani ...
import sys, xml.etree.ElementTree as T
f = sys.argv[1]
r = T.parse(f).getroot()
for a in sys.argv[2:]:
    k, v = a.split('=', 1)
    for e in list(r):
        if e.get('name') == k: r.remove(e)
    if v in ('true', 'false'): T.SubElement(r, 'boolean', name=k, value=v)
    elif v.lstrip('-').isdigit(): T.SubElement(r, 'int', name=k, value=v)
    else: T.SubElement(r, 'string', name=k).text = v
T.ElementTree(r).write(f, encoding='utf-8', xml_declaration=True)
