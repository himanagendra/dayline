"""Exercise the shipped APK and Android call provider on the disposable CI emulator."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "app.dayline.calendar"

def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True, timeout=30)

def tree():
    adb("shell","uiautomator","dump","/sdcard/dayline-ui.xml")
    return ET.fromstring(adb("exec-out","cat","/sdcard/dayline-ui.xml"))

def find(text, clickable=False):
    labels=[]
    for _ in range(10):
        try:
            nodes=list(tree().iter("node"))
        except ET.ParseError:
            time.sleep(.5)
            continue
        labels=[(n.get("content-desc") or n.get("text") or "") for n in nodes]
        matches=[n for n in nodes if any(text in n.get(k,"") for k in ("content-desc","text"))]
        if clickable:
            matches=[n for n in matches if n.get("clickable")=="true" and n.get("enabled")=="true"]
        if matches:
            return next((n for n in matches if text in [n.get("text"),n.get("content-desc")]),matches[0])
        if text=="Real-time backup":scroll()
        time.sleep(.5)
    raise AssertionError(f"Missing control: {text}; synthetic emulator screen: {labels}")

def tap(text):
    node=find(text,True)
    left,top,right,bottom=map(int,re.findall(r"\d+",node.get("bounds")))
    print("Tap",text,node.get("class"),node.get("bounds"),flush=True)
    adb("shell","input","tap",(left+right)//2,(top+bottom)//2)
    time.sleep(.6)

def scroll():
    w,h=map(int,re.findall(r"\d+",adb("shell","wm","size").splitlines()[-1]))
    adb("shell","input","swipe",w//2,h*2//3,w//2,h//3,700)
    time.sleep(.8)

assert adb("shell","getprop","ro.kernel.qemu").strip() == "1", "Emulator only"
adb("shell","pm","grant",PACKAGE,"android.permission.READ_PHONE_STATE")
tap("Settings")
find("Under each date")
tap("Real-time backup")
time.sleep(2)
armed=False
for job in (72351,72352):
    check=subprocess.run(["adb","shell","cmd","jobscheduler","get-job-state",PACKAGE,str(job)],capture_output=True,text=True)
    if check.returncode==0:armed=True
if not armed:
    print("Synthetic emulator UI after tap:", [(n.get("text"),n.get("content-desc"),n.get("bounds"),n.get("checked")) for n in tree().iter("node") if n.get("text") or n.get("content-desc")],flush=True)
    # A WebView may report accessibility bounds for a control behind the fixed bottom bar.
    scroll()
    tap("Real-time backup")
    time.sleep(3)
    assert any(subprocess.run(["adb","shell","cmd","jobscheduler","get-job-state",PACKAGE,str(j)],capture_output=True).returncode==0 for j in (72351,72352)), "Real-time backup was not armed"
adb("shell","input","keyevent","KEYCODE_HOME")

# Use the emulator modem to exercise ring and disconnect broadcasts without a network call.
adb("emu","gsm","call","5550107")
time.sleep(3)
adb("emu","gsm","cancel","5550107")
time.sleep(4)

# Delayed writes and corrections also occur without telephony broadcasts (e.g. a dialer update).
# These two unmistakable test rows must survive revocation of access to the live collection.
uri = "content://call_log/calls"
stamp = int(time.time() * 1000) - 3600000
for i, kind in enumerate([3, 2]):
    result = adb("shell","content","insert","--uri",uri,
        "--bind","number:s:555010"+str(i),"--bind","date:l:"+str(stamp+i),
        "--bind","duration:l:0","--bind","type:i:"+str(kind),"--bind","presentation:i:1")
    assert "Error" not in result, result
time.sleep(5)
result = adb("shell","content","update","--uri",uri,"--where","date="+str(stamp+1),"--bind","duration:l:487")
assert "Error" not in result, result
time.sleep(18)
print("Synthetic provider rows:",adb("shell","content","query","--uri",uri,"--projection","date:type:duration"),flush=True)
print("Backup jobs:",subprocess.check_output(["adb","shell","dumpsys","jobscheduler",PACKAGE],text=True)[-8000:],flush=True)

adb("shell","pm","revoke",PACKAGE,"android.permission.READ_CALL_LOG")
adb("shell","am","start","-W","-n",PACKAGE+"/.MainActivity")
tap("Call log")
tap("Outgoing")
find("8m 7s")
assert find("1 call · Latest first") is not None
tap("Missed")
find("5550100")
tap("Calendar")
tap("Settings")
find("Under each date")
find("Last ring detected")
tap("Real-time backup")
time.sleep(1)
# Both alternating content watchers must be removed when disabled.
for job in (72351,72352):
    result=subprocess.run(["adb","shell","cmd","jobscheduler","get-job-state",PACKAGE,str(job)],capture_output=True,text=True)
    assert "waiting" not in result.stdout and "ready" not in result.stdout
print("Verified ringing, archived missed/outgoing calls, late duration update, deduplication, and disable.")
