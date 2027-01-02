"""実機に近い条件での確認。何が止まり、何が残ったかをプロセスIDで見る。"""
import re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path

PKG = "com.end2120.memdroid"
SHOTS = Path("shots"); SHOTS.mkdir(exist_ok=True)
results = []
LOG = open(SHOTS / "result.txt", "w")
_print = print
def print(*a, **k):
    _print(*a, **k); _print(*a, file=LOG, flush=True)

def adb(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace")
    if check and r.returncode: sys.exit(f"adb {a}: {r.stdout}{r.stderr}")
    return r.stdout
def sh(c): return adb("shell", c)
def save(name, text): (SHOTS / name).write_text(text)
def check(name, ok, info=""):
    results.append(bool(ok)); print(("OK  " if ok else "NG  ") + name, info, flush=True)
def pids(p): return set(sh(f"pidof {p}").split())
def shot(name):
    (SHOTS / f"{name}.png").write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def nodes():
    for _ in range(5):
        sh("uiautomator dump /sdcard/ui.xml")
        x = sh("cat /sdcard/ui.xml")
        try: return list(ET.fromstring(x).iter("node"))
        except ET.ParseError: time.sleep(1)
    return []
def find(text, contains=False):
    for n in nodes():
        for v in (n.get("text"), n.get("content-desc")):
            if v and (v == text or contains and text in v):
                l, t, r, b = map(int, re.findall(r"\d+", n.get("bounds")))
                return (l + r) // 2, (t + b) // 2
def tap(text, contains=False):
    p = find(text, contains)
    if not p: print("見つからない:", text, flush=True); return False
    sh(f"input tap {p[0]} {p[1]}"); time.sleep(1.5); return True
def home(): sh("input keyevent HOME"); time.sleep(2)
def launcher(p): return sh(f"cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {p}").split()[-1]
def launch(p, hidden=False):
    # hidden=履歴に残さずに開く → ホームに戻ると「閉じたのに裏に残っているアプリ」になる
    sh(f"am start -W -n {launcher(p)} -f {'0x10800000' if hidden else '0x10000000'}"); time.sleep(4)
def start_root():
    subprocess.Popen(["adb", "shell", "/data/local/tmp/su --serve"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL); time.sleep(1)

adb("root"); time.sleep(3); adb("wait-for-device")
sh("setenforce 0")
adb("push", "out/su", "/data/local/tmp/su", check=True); sh("chmod 755 /data/local/tmp/su")
print(sh("ls -l /system/xbin/su; mount --bind /data/local/tmp/su /system/xbin/su; ls -l /system/xbin/su"))
start_root()
sh("settings put global window_animation_scale 0; settings put secure immersive_mode_confirmations confirmed")
save("am-compact-help.txt", sh("am help | grep -A12 -i compact"))

adb("install", "-g", "out/Memdroid.apk", check=True)
for p in ("com.samsung.android.app.tips", "com.samsung.android.app.spage"): adb("install", f"out/{p}.apk", check=True)
have = sh("pm list packages")
def pick(*c): return next(p for p in c if f"package:{p}\n" in have)
RECENT = pick("com.google.android.deskclock", "com.android.deskclock")
UNNEEDED = pick("com.google.android.calendar", "com.google.android.apps.photos", "com.android.gallery3d")
EXCLUDED = pick("com.google.android.contacts", "com.android.contacts")
STOP = pick("com.google.android.youtube", "com.android.chrome", "com.google.android.apps.maps")
FRONT = "com.android.settings"

# 設定を書き込んでから起動する(除外と「常に停止」を1つずつ)
uid = re.search(r"uid:(\d+)", sh(f"pm list packages -U {PKG}"))[1]
xml = f"""<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name="realtime" value="true" /><int name="graceSec" value="0" />
<set name="exclude"><string>{EXCLUDED}</string></set><set name="stop"><string>{STOP}</string></set></map>"""
save("prefs.xml", xml); adb("push", "shots/prefs.xml", "/data/local/tmp/p.xml")
d = f"/data/data/{PKG}/shared_prefs"
sh(f"mkdir -p {d} && cp /data/local/tmp/p.xml {d}/memdroid.xml && chown -R {uid}:{uid} {d} && chmod 771 {d} && chmod 660 {d}/memdroid.xml && restorecon -R {d}")

print("== 自動で止まるか")
launch(UNNEEDED, True); home(); launch(EXCLUDED, True); home(); launch(STOP, True); home(); launch(RECENT); home(); launch(FRONT)
before = {p: pids(p) for p in (UNNEEDED, EXCLUDED, STOP, RECENT, FRONT)}
print({k: (v, sh(f"cat /proc/{min(v)}/oom_score_adj").strip() if v else None) for k, v in before.items()})
save("recents.txt", sh("dumpsys activity recents")); save("ps.txt", sh("ps -A -w -o PID,NAME"))
# 画面を奪わずに常時管理だけを始める
sh(f"am start-foreground-service -n {PKG}/.MonitorService"); time.sleep(50)
after = {p: pids(p) for p in before}
print(after)
check("使い終わったアプリが止まる", before[UNNEEDED] and not before[UNNEEDED] & after[UNNEEDED], UNNEEDED)
check("除外したアプリは残る", before[EXCLUDED] and before[EXCLUDED] <= after[EXCLUDED], EXCLUDED)
check("履歴にあるアプリは残る", before[RECENT] and before[RECENT] <= after[RECENT], RECENT)
check("画面に出ているアプリは残る", before[FRONT] and before[FRONT] <= after[FRONT], FRONT)
check("「常に停止」が強制停止になる", "stopped=true" in sh(f"dumpsys package {STOP} | grep 'User 0:'"), STOP)
check("使い終わったアプリは通知を受け取れる状態", "stopped=false" in sh(f"dumpsys package {UNNEEDED} | grep 'User 0:'"))
check("サービスが動き続けている", pids(PKG))
save("meminfo-self.txt", sh(f"dumpsys meminfo {PKG}"))
save("notification.txt", sh(f"dumpsys notification --noredact | grep -A40 {PKG} | head -60"))

print("== 画面")
launch(UNNEEDED, True); home()
launch(PKG); time.sleep(8); shot("1-home")
tap("不要なアプリを止める"); time.sleep(1); shot("2-home-after"); time.sleep(6); sh("input swipe 500 1800 500 500"); time.sleep(1); shot("3-home-log")
tap("アプリ"); time.sleep(5); shot("4-apps")
tap("すべて"); time.sleep(2); shot("5-apps-all")
tap("除外"); time.sleep(1); shot("6-apps-excluded")
n = find("起動したまま", True)
if n: sh(f"input tap {n[0]} {n[1]}"); time.sleep(1.5); shot("7-rule-dialog"); sh("input keyevent BACK")
tap("機能"); time.sleep(3); shot("8-features")
tap("Galaxy Tips"); shot("9-feature-dialog"); tap("オフにする"); time.sleep(4)
check("機能をオフにできる", "com.samsung.android.app.tips" in sh("pm list packages -d")); shot("10-feature-off")
tap("すべて元に戻す"); tap("元に戻す"); time.sleep(5)
check("すべて元に戻せる", "com.samsung.android.app.tips" not in sh("pm list packages -d"))
check("「常に停止」の制限も戻る", "ignore" not in sh(f"cmd appops get {STOP} RUN_ANY_IN_BACKGROUND"), sh(f"cmd appops get {STOP} RUN_ANY_IN_BACKGROUND").strip())
tap("設定"); time.sleep(1); shot("11-settings"); sh("input swipe 500 1800 500 300"); time.sleep(1); shot("12-settings-bottom")
sh("cmd uimode night yes"); time.sleep(4); tap("ホーム"); time.sleep(4); shot("13-home-dark"); tap("アプリ"); time.sleep(4); shot("14-apps-dark")
sh("cmd uimode night no")
sh("cmd statusbar expand-notifications"); time.sleep(3); shot("15-notification"); sh("cmd statusbar collapse"); 

print("== rootが使えないとき")
sh(f"am force-stop {PKG}"); sh("pkill -f memdroid-sud; pkill -f '/data/local/tmp/su'"); time.sleep(2)
launch(PKG); time.sleep(5); shot("16-no-root")
check("rootがなくても落ちない", pids(PKG)); check("rootがないことを知らせる", find("root権限がないため", True))
start_root(); time.sleep(14); shot("17-root-back")
check("rootが戻ると自動で再開する", not find("root権限がないため", True))

home()
log = adb("logcat", "-d", "-v", "time"); save("logcat.txt", log)
mine = [l for l in log.splitlines() if re.search(r"[VDIWE]/Memdroid", l)]; print("\n".join(mine[-60:]))
crash = re.findall(r"FATAL EXCEPTION[\s\S]{0,200}" + re.escape(PKG) + r"[\s\S]{0,1500}", log)
check("クラッシュなし", not crash, crash[:1])
check("停止処理のエラーなし", not [l for l in mine if "E/Memdroid" in l])
print(f"{sum(results)}/{len(results)}")
sys.exit(0 if all(results) else 1)
