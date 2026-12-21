"""Validate shared assets and target membership without requiring Xcode.
Development only: python -m pip install openstep-parser==2.0.3
"""
import json
from pathlib import Path
import plistlib
from xml.etree import ElementTree as ET
from openstep_parser import OpenStepDecoder

mobile = Path(__file__).resolve().parents[1]
root = mobile / "ios"
proj = root / "MusicDock.xcodeproj"
with (proj / "project.pbxproj").open(encoding="utf8") as f:
    pbx = OpenStepDecoder.ParseFromFile(f)
objects = pbx["objects"]
assert objects[pbx["rootObject"]]["isa"] == "PBXProject"
scheme = ET.parse(proj / "xcshareddata/xcschemes/MusicDock.xcscheme")
target = objects[scheme.find(".//BuildableReference").attrib["BlueprintIdentifier"]]
assert target["name"] == "MusicDock"
built = set()
for phase in target["buildPhases"]:
    for f in objects[phase]["files"]:
        path = (root / objects[objects[f]["fileRef"]]["path"]).resolve()
        assert path.exists(), path
        built.add(path)
assert set(root.glob("*.swift")) <= built
assert set((mobile / "shared").glob("*")) <= built
icon = root / "Assets.xcassets/AppIcon.appiconset"
entry = json.loads((icon / "Contents.json").read_text())["images"][0]
png = (icon / entry["filename"]).read_bytes()
assert int.from_bytes(png[16:20],"big") == int.from_bytes(png[20:24],"big") == 1024 and png[25] == 2
plist = plistlib.loads((root / "Info.plist").read_bytes())
assert "audio" in plist["UIBackgroundModes"]
domains = plist["NSAppTransportSecurity"]["NSExceptionDomains"]
network = ET.parse(mobile / "android/res/xml/network.xml")
assert set(domains) == {e.text for e in network.findall(".//domain")}
manifest = ET.parse(mobile / "android/AndroidManifest.xml")
assert manifest.getroot().get("package") == "com.ruic.musicdock"
assert len(manifest.findall("uses-permission")) == 4
print("MusicDock projects OK:",len(built),"Xcode inputs, icon, scheme, manifest, transport domains")

accounts = json.loads((mobile / "shared/accounts.json").read_text(encoding="utf8"))
ns = "{http://schemas.android.com/apk/res/android}"
assert {p["package"] for p in accounts} == {e.get(ns+"name") for e in manifest.findall("./queries/package")}
assert manifest.find(".//intent-filter/data").get(ns+"scheme") in plist["CFBundleURLTypes"][0]["CFBundleURLSchemes"]
assert manifest.find(".//intent-filter/data").get(ns+"host") == "oauth"
print("Account resources, 5 package declarations and callback scheme OK")
