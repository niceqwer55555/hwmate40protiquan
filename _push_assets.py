import zipfile, subprocess, sys, os
apk = r"F:\PY\hwmate40protiquan\releases\huazi-root-NOH-AN00-v2.1.apk"
adb = r"D:\Tools\AndroidSDK\platform-tools\adb.exe"
s = "H4K0220924002940"
z = zipfile.ZipFile(apk)
names = [n for n in z.namelist() if n.startswith("assets/") and "/" not in n[len("assets/"):]]
tmpdir = os.environ.get("TEMP", ".")
for n in names:
    data = z.read(n)
    fn = os.path.join(tmpdir, "asset_" + os.path.basename(n))
    with open(fn, "wb") as f: f.write(data)
    r = subprocess.run([adb, "-s", s, "push", fn, "/data/local/tmp/" + os.path.basename(n)], capture_output=True, text=True)
    os.remove(fn)
    print(("OK " if r.returncode == 0 else "FAIL ") + os.path.basename(n))