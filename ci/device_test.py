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
def find(text, contains=False, last=False):
    for n in (reversed(nodes()) if last else nodes()):
        for v in (n.get("text"), n.get("content-desc")):
            if v and (v == text or contains and text in v):
                l, t, r, b = map(int, re.findall(r"\d+", n.get("bounds")))
                return (l + r) // 2, (t + b) // 2
def tap(text, contains=False, last=False):
    p = find(text, contains, last)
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
adb("push", "out/su", "/data/local/tmp/su", check=True); sh("cd /data/local/tmp && mkdir -p xbin && cp su xbin/su && chmod 755 su xbin xbin/su")
# アプリはzygoteの名前空間を引き継ぐため、そちらにも差し込む
def bind(ps): print(sh("; ".join(f"/data/local/tmp/su --bind {p} 2>&1" for p in ps)).strip())
bind(["1", *sh("pidof zygote64 zygote").split()])
start_root()
sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
sh("settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000")
save("am-compact-help.txt", sh("am help | grep -A12 -i compact"))

adb("install", "-g", "out/Memdroid.apk", check=True)
UNNEEDED, EXCLUDED, RECENT, STOP, STOPRECENT, FRONT, PLAYER = ("ci." + x for x in ("unneeded", "excluded", "recent", "stop", "stoprecent", "front", "player"))
STUBS = (UNNEEDED, EXCLUDED, RECENT, STOP, STOPRECENT, FRONT, PLAYER)
for p in (*STUBS, "com.samsung.android.app.tips", "com.samsung.android.app.spage"): adb("install", "-g", f"out/{p}.apk", check=True)
def anon(p): return sum(int(x) for x in re.findall(r"RssAnon:\s*(\d+)", "".join(sh(f"cat /proc/{i}/status") for i in pids(p))))
def adj(p): return [sh(f"cat /proc/{i}/oom_score_adj").strip() for i in pids(p)]

# 設定を書き込んでから起動する
uid = re.search(r"uid:(\d+)", sh(f"pm list packages -U {PKG}"))[1]
d = f"/data/data/{PKG}/shared_prefs"
def write_prefs(body):
    save("prefs.xml", f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>{body}</map>"); adb("push", "shots/prefs.xml", "/data/local/tmp/p.xml")
    sh(f"mkdir -p {d} && cp /data/local/tmp/p.xml {d}/memdroid.xml && chown -R {uid}:{uid} {d} && chmod 771 {d} && chmod 660 {d}/memdroid.xml && restorecon -R {d}")
write_prefs(f"""<boolean name="realtime" value="true" /><int name="graceSec" value="0" />
<set name="exclude"><string>{EXCLUDED}</string></set><set name="stop"><string>{STOP}</string><string>{STOPRECENT}</string></set>""")

print("== 自動で止まるか")
for p in (UNNEEDED, EXCLUDED, STOP, PLAYER): launch(p, True); home()   # 閉じた(履歴にない)アプリ
for p in (RECENT, STOPRECENT): launch(p); home()                        # 履歴に残したアプリ
launch(FRONT)
before = {p: pids(p) for p in STUBS}
print({p: (before[p], adj(p), anon(p)) for p in STUBS})
save("recents.txt", sh("dumpsys activity recents")); save("ps.txt", sh("ps -A -w -o PID,NAME"))
avail0 = int(re.search(r"MemAvailable:\s*(\d+)", sh("cat /proc/meminfo"))[1])
# 画面を奪わずに常時管理だけを始める
print(sh(f"am start-foreground-service -n {PKG}/.MonitorService").strip()); time.sleep(3)
for p in pids(PKG):
    print(sh(f"ls -ld /proc/{p}/root/system/xbin /proc/{p}/root/system/xbin/su"))
bind(pids(PKG))
for _ in range(20):
    time.sleep(5)
    if "root=true" in adb("logcat", "-d", "-s", "Memdroid"): break
else:
    print(adb("logcat", "-d", "-s", "Memdroid")[-1500:]); print(adb("logcat", "-d")[-200000:].count("avc:")); sys.exit("テスト用のrootにつながりません")
time.sleep(45)
after = {p: pids(p) for p in STUBS}
print(after, "MemAvailable +%d MB" % ((int(re.search(r"MemAvailable:\s*(\d+)", sh("cat /proc/meminfo"))[1]) - avail0) // 1024))
def died(p): return bool(before[p]) and not before[p] & after[p]
def kept(p): return bool(before[p]) and before[p] <= after[p]
check("閉じたアプリが止まる", died(UNNEEDED))
check("閉じたアプリは通知を受け取れる状態のまま", "stopped=false" in sh(f"dumpsys package {UNNEEDED} | grep 'User 0:'"))
check("「常に停止」は強制停止になる", died(STOP) and "stopped=true" in sh(f"dumpsys package {STOP} | grep 'User 0:'"))
check("除外したアプリは残る", kept(EXCLUDED))
check("履歴に残したアプリは残る", kept(RECENT))
check("「常に停止」でも履歴にある間は残る", kept(STOPRECENT))
check("画面に出ているアプリは残る", kept(FRONT))
check("再生中のようなアプリは閉じても残る", kept(PLAYER), adj(PLAYER))
check("サービスが動き続けている", pids(PKG))
print(sh("ps -A -o TIME+,RSS,NAME | grep -E 'memdroid|TIME'")); print(adb("logcat", "-d", "-s", "Memdroid:D")[-600:])
save("meminfo-self.txt", sh(f"dumpsys meminfo {PKG}"))

print("== 画面を消したとき")
launch(UNNEEDED, True); home(); p0 = pids(UNNEEDED); sh("input keyevent SLEEP"); time.sleep(35)
check("画面オフで整理される", p0 and not p0 & pids(UNNEEDED)); sh("input keyevent WAKEUP; wm dismiss-keyguard"); time.sleep(3)

print("== 画面")
sh(f"am force-stop {FRONT}"); launch(UNNEEDED, True); home(); launch(FRONT)
launch(PKG); time.sleep(3); shot("1-home")
p0, a0 = pids(FRONT), anon(FRONT); print(p0, adj(FRONT), a0)
tap("不要なアプリを止める"); time.sleep(1); shot("2-home-after"); time.sleep(7)
a1 = anon(FRONT); print("圧縮:", a0, "->", a1, "KB", pids(FRONT))
check("起動中のアプリは止めずに圧縮される", p0 and p0 == pids(FRONT) and a1 < a0 * 0.6 and "compacted" in adb("logcat", "-d", "-s", "Memdroid"))
sh("input swipe 500 1800 500 500"); time.sleep(1); shot("3-home-log")
tap("アプリ"); time.sleep(5); shot("4-apps")
tap("すべて"); time.sleep(2); shot("5-apps-all")
tap("除外"); time.sleep(1); shot("6-apps-excluded")
n = find("起動したまま", True)
if n: sh(f"input tap {n[0]} {n[1]}"); time.sleep(1.5); shot("7-rule-dialog"); sh("input keyevent BACK"); time.sleep(1)
tap("すべて"); time.sleep(1); tap(FRONT); tap("常に停止", last=True); time.sleep(4); shot("7b-rule-stop")
check("「常に停止」で裏での実行も制限される", "ignore" in sh(f"cmd appops get {FRONT} RUN_ANY_IN_BACKGROUND"))
tap("機能"); time.sleep(3); shot("8-features")
tap("Galaxy Tips"); shot("9-feature-dialog"); tap("オフにする"); time.sleep(4)
check("機能をオフにできる", "com.samsung.android.app.tips" in sh("pm list packages -d")); shot("10-feature-off")
tap("すべて元に戻す"); tap("元に戻す"); time.sleep(5)
check("すべて元に戻せる", "com.samsung.android.app.tips" not in sh("pm list packages -d"))
check("「常に停止」の制限も戻る", "ignore" not in sh(f"cmd appops get {FRONT} RUN_ANY_IN_BACKGROUND"))
tap("設定"); time.sleep(1); shot("11-settings"); sh("input swipe 500 1800 500 300"); time.sleep(1); shot("12-settings-bottom")
sh("cmd uimode night yes"); time.sleep(4); tap("ホーム"); time.sleep(4); shot("13-home-dark"); tap("アプリ"); time.sleep(4); shot("14-apps-dark")
sh("cmd uimode night no")
sh("cmd statusbar expand-notifications"); time.sleep(3); shot("15-notification"); sh("cmd statusbar collapse"); 

print("== rootが使えないとき")
sh(f"am force-stop {PKG}"); sh("pkill -x su"); time.sleep(2)
launch(PKG); bind(pids(PKG)); time.sleep(5); shot("16-no-root")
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
