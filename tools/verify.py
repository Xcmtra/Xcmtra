"""Validate the published catalog and the JARs it references."""
import json
import re
from pathlib import Path, PurePosixPath
import subprocess
import sys
import tempfile
from urllib.parse import urlsplit
from xml.etree import ElementTree
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
BASE = "https://raw.githubusercontent.com/Xcmtra/Xcmtra/main/"
ANDROID = "{http://schemas.android.com/apk/res/android}"

def require(condition, message):
    if not condition:
        raise ValueError(message)

def verify(index):
    require(re.fullmatch(r"[0-9a-f]{64}", index.signingKey), "Invalid signing-key fingerprint")
    require(index.WhichOneof("extensions") == "extensionList", "The catalog must contain an extension list")
    require(index.extensionList.extensions, "The catalog must contain at least one extension")
    packages = set()
    sources = set()
    entries = set()
    classes = set()
    jars = []
    for extension in index.extensionList.extensions:
        package = extension.packageName
        resource = extension.resources
        require(package and package not in packages, f"Missing or duplicate package: {package}")
        packages.add(package)
        require(resource.HasField("apkUrl"), f"{package}: missing apkUrl in the binary index")
        require(resource.iconUrl.startswith("https://") and urlsplit(resource.iconUrl).hostname,
                f"{package}: missing HTTPS icon URL")
        relative = resource.jarUrl.removeprefix(BASE)
        require(re.fullmatch(r"jar/[A-Za-z0-9_.-]+\.jar", relative), f"{package}: invalid repository JAR URL")
        path = ROOT / relative
        require(path.resolve().parent == ROOT / "jar", f"{package}: JAR path escapes the repository")
        jars.append(path)

        require(extension.sources, f"{package}: no registered sources")
        for source in extension.sources:
            require(source.id > 0 and source.id not in sources, f"{package}: missing or duplicate source ID")
            sources.add(source.id)

        with ZipFile(path) as archive:
            names = archive.namelist()
            require(len(names) == len(set(names)), f"{package}: duplicate archive entries")
            for name in names:
                require(not name.startswith("/") and "\\" not in name and ".." not in PurePosixPath(name).parts,
                        f"{package}: unsafe archive entry {name}")
            manifest = ElementTree.fromstring(archive.read("AndroidManifest.xml"))
            require(manifest.get("package") == package, f"{package}: manifest package mismatch")
            require(manifest.get(ANDROID + "versionCode") == str(extension.versionCode)
                    and manifest.get(ANDROID + "versionName") == extension.versionName,
                    f"{package}: version mismatch between manifest and index")
            metadata = {e.get(ANDROID + "name"): e.get(ANDROID + "value")
                        for e in manifest.findall("application/meta-data")}
            require(metadata.get("tachiyomix.extensionLib") == extension.extensionLib,
                    f"{package}: extension library mismatch")
            require(metadata.get("tachiyomix.contentWarning") == str(extension.contentWarning - 1),
                    f"{package}: content classification mismatch")
            entry = metadata.get("tachiyomi.extension.class", "")
            require(entry and entry not in entries, f"{package}: missing or duplicate entry class")
            entries.add(entry)
            if entry.startswith("."):
                entry = package + entry
            require(entry.replace(".", "/") + ".class" in names, f"{package}: entry class is missing")
            jar_classes = {name for name in names if name.endswith(".class")}
            require(not jar_classes & classes, f"{package}: class name shared by multiple JARs")
            classes.update(jar_classes)

    subprocess.run(["java", str(ROOT / "tools/VerifyJars.java"), index.signingKey,
                    *(str(path) for path in jars)], check=True)
    return len(jars)

def main():
    with tempfile.TemporaryDirectory() as directory:
        subprocess.run([sys.executable, "-m", "grpc_tools.protoc", "-I", str(ROOT / "tools"),
                        "--python_out=" + directory, str(ROOT / "tools/index.proto")], check=True)
        sys.path.insert(0, directory)
        import index_pb2
        from google.protobuf.json_format import ParseDict
        index = index_pb2.Index.FromString((ROOT / "index.pb").read_bytes())
        readable = ParseDict(json.loads((ROOT / "index.json").read_text(encoding="utf-8")), index_pb2.Index())
        require(index == readable, "index.pb and index.json present different catalogs")
        print(f"Verified {verify(index)} catalog entries and signed JARs.")

if __name__ == "__main__":
    main()
