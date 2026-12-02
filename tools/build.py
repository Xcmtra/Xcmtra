"""Compile and sign the UniManga JAR and generate Xcmtra's Protobuf index locally."""
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
import urllib.request
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "build"
SOURCE = ROOT / "src/ar/unimanga"
PACKAGE = "eu.kanade.tachiyomi.extension.ar.unimanga"
VERSION = "1.6.1"
CODE = 106001
SOURCE_ID = 471204591584820041
FILENAME = f"xcmtra-unimanga-{VERSION}.jar"
MAVEN = "https://repo.maven.apache.org/maven2/"
REPO_URL = "https://raw.githubusercontent.com/Xcmtra/Xcmtra/main"
CURATED = ROOT / "third-party/keiyoushi-sources.json"

DEPENDENCIES = {
    "api.aar": "https://jitpack.io/com/github/keiyoushi/extensions-lib/42255ee5fa/extensions-lib-42255ee5fa.aar",
    "android.jar": MAVEN + "com/google/android/android/4.1.1.4/android-4.1.1.4.jar",
    "okhttp.jar": MAVEN + "com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar",
    "okio.jar": MAVEN + "com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0.jar",
    "kotlin.jar": MAVEN + "org/jetbrains/kotlin/kotlin-stdlib/1.9.25/kotlin-stdlib-1.9.25.jar",
    "jsoup.jar": MAVEN + "org/jsoup/jsoup/1.18.3/jsoup-1.18.3.jar",
}

DEPENDENCY_SHA256 = {
    "api.aar": "942a7433346117f19554fd2e67a27f56e11d1061a5cfbb89a01314190b916d09",
    "android.jar": "84072541cbb711eff89f7277100ff854929a446dba7ceb1b195c340e0b4fd3cb",
    "okhttp.jar": "b1050081b14bb7a3a7e55a4d3ef01b5dcfabc453b4573a4fc019767191d5f4e0",
    "okio.jar": "67543f0736fc422ae927ed0e504b98bc5e269fda0d3500579337cb713da28412",
    "kotlin.jar": "f9cdcdbff1f5de85380ae526977e683726c2aa42db1ed6e6e50ae89e496e95fd",
    "jsoup.jar": "5be1ccd3228ae5fd6eed1bd6d827bac2bc65b91c20e9957d16ea65f739f15302",
}

def run(*args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)

def signing_environment():
    env = os.environ.copy()
    supplied_key = env.get("XCMTRA_KEYSTORE")
    if supplied_key:
        if not env.get("XCMTRA_KEY_PASSWORD"):
            raise SystemExit("Set XCMTRA_KEY_PASSWORD for the supplied keystore.")
        return Path(supplied_key).resolve(), env.get("XCMTRA_KEY_ALIAS", "xcmtra"), env

    key = BUILD / "development.p12"
    password = BUILD / "development-password"
    if not password.exists() and key.exists():
        raise SystemExit("Missing password for the existing development signing key.")
    if not password.exists():
        password.touch(mode=0o600)
        password.write_text(secrets.token_urlsafe(32), encoding="utf-8")
    env["XCMTRA_KEY_PASSWORD"] = password.read_text(encoding="utf-8")
    if not key.exists():
        run("keytool", "-genkeypair", "-keystore", str(key), "-storetype", "PKCS12",
            "-alias", "xcmtra", "-storepass:env", "XCMTRA_KEY_PASSWORD",
            "-dname", "CN=Xcmtra development", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "3650", env=env)
        key.chmod(0o600)
    return key, "xcmtra", env

def build(source=SOURCE, filename=FILENAME):
    dependencies = BUILD / "deps"
    dependencies.mkdir(parents=True, exist_ok=True)
    for name, url in DEPENDENCIES.items():
        path = dependencies / name
        if path.exists():
            data = path.read_bytes()
        else:
            with urllib.request.urlopen(url, timeout=45) as response:
                data = response.read()
        if hashlib.sha256(data).hexdigest() != DEPENDENCY_SHA256[name]:
            raise SystemExit(f"Dependency checksum mismatch: {name}")
        if not path.exists():
            path.write_bytes(data)
    with ZipFile(dependencies / "api.aar") as archive:
        (dependencies / "api.jar").write_bytes(archive.read("classes.jar"))

    unsigned = BUILD / filename
    java_files = sorted(source.rglob("*.java"))
    jar_names = ["api.jar", *(name for name in DEPENDENCIES if name.endswith(".jar"))]
    classpath = os.pathsep.join(str(dependencies / name) for name in jar_names)
    with tempfile.TemporaryDirectory(dir=BUILD) as class_dir:
        classes = Path(class_dir)
        run("java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "11", "-target", "11",
            "-Xlint:-options", "-encoding", "UTF-8", "-proc:none", "-cp", classpath,
            "-d", str(classes), *(str(path) for path in java_files))
        with ZipFile(unsigned, "w", ZIP_DEFLATED) as archive:
            archive.write(source / "AndroidManifest.xml", "AndroidManifest.xml")
            for path in sorted(classes.rglob("*.class")):
                archive.write(path, path.relative_to(classes))

    key, alias, env = signing_environment()
    signed = ROOT / "jar" / filename
    signed.parent.mkdir(exist_ok=True)
    certificate = run("keytool", "-exportcert", "-alias", alias, "-keystore", str(key),
                      "-storepass:env", "XCMTRA_KEY_PASSWORD", env=env, capture_output=True).stdout
    fingerprint = hashlib.sha256(certificate).hexdigest()
    if CURATED.exists() and json.loads(CURATED.read_text(encoding="utf-8"))["signingKey"] != fingerprint:
        raise SystemExit("The curated JARs use a different signing key. Re-sign them before rebuilding this index.")
    run("java", "-m", "jdk.jartool/sun.security.tools.jarsigner.Main", "-keystore", str(key),
        "-storepass:env", "XCMTRA_KEY_PASSWORD", "-sigfile", "CERT", "-signedjar", str(signed),
        str(unsigned), alias, env=env)
    return fingerprint

def write_index(fingerprint):
    run(sys.executable, "-m", "grpc_tools.protoc", "-I", str(ROOT / "tools"),
        "--python_out=" + str(BUILD), str(ROOT / "tools/index.proto"))
    sys.path.insert(0, str(BUILD))
    import index_pb2
    from google.protobuf.json_format import MessageToJson, ParseDict
    from verify import verify

    index = index_pb2.Index(name="Xcmtra", badgeLabel="AR", signingKey=fingerprint)
    index.contact.website = "https://github.com/Xcmtra/Xcmtra"
    extension = index.extensionList.extensions.add(
        name="UniManga", packageName=PACKAGE, extensionLib="1.6", versionCode=CODE,
        versionName=VERSION, contentWarning=index_pb2.CONTENT_WARNING_MIXED,
    )
    extension.resources.apkUrl = ""
    extension.resources.iconUrl = f"{REPO_URL}/icon/{PACKAGE}.png"
    extension.resources.jarUrl = f"{REPO_URL}/jar/{FILENAME}"
    extension.sources.add(id=SOURCE_ID, name="UniManga", language="ar", homeUrl="https://unimanga.net")
    if CURATED.exists():
        curated = json.loads(CURATED.read_text(encoding="utf-8"))
        if curated["signingKey"] != fingerprint:
            raise ValueError("The curated JARs and UniManga must use the same signing key.")
        for item in curated["entries"]:
            ParseDict(item["extension"], index.extensionList.extensions.add())
    verify(index)
    binary = index.SerializeToString()
    decoded = index_pb2.Index.FromString(binary)
    assert decoded == index and decoded.extensionList.extensions[0].resources.HasField("apkUrl")
    (ROOT / "index.pb").write_bytes(binary)
    json_index = json.loads(MessageToJson(index))
    (ROOT / "index.json").write_text(json.dumps(json_index, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

if __name__ == "__main__":
    import grpc_tools  # Ensure the index compiler is available before modifying build outputs.
    if sys.argv[1:] == ["hentailek"]:
        write_index(build(ROOT / "src/ar/hentailek", "xcmtra-hentailek-1.6.5.jar"))
    elif not sys.argv[1:]:
        write_index(build())
    else:
        raise SystemExit("Usage: python tools/build.py [hentailek]")
