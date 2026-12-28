import re, sys
import xml.etree.ElementTree as ET

for node in ET.parse(sys.argv[1]).iter("node"):
    if sys.argv[2] in (node.get("text"), node.get("content-desc")):
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        print((left + right) // 2, (top + bottom) // 2)
        break
else:
    sys.exit(1)
