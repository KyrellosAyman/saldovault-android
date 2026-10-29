"""Reuse native observation and input on the independent, disposable restore AVD."""
import subprocess
from f21_device import android, ROOT, tree, tap_native, scroll_app, focused_window, wait_for

android.SERIAL="emulator-19030"
android.AVD="SaldoVault_UXF21_Restore_API36"
android.EVIDENCE=ROOT/"docs/evidence/ux-f21/destination01"
android.ENV["ADB_SERVER_SOCKET"]="tcp:127.0.0.1:5083"
android.ENV["ANDROID_ADB_SERVER_PORT"]="5083"
android.ENV["ANDROID_SERIAL"]=android.SERIAL


def raw(*args,serial=android.SERIAL):
    return subprocess.check_output([str(android.ADB),"-P","5083","-s",serial,*map(str,args)],env=android.ENV,timeout=180,stderr=subprocess.STDOUT)


android.raw=raw
