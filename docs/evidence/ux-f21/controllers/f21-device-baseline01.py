"""Reuse the sealed native OS-input recorder on the same owned synthetic AVD."""
from pathlib import Path
import sys

ROOT=Path(__file__).resolve().parents[4]
sys.path.insert(0,str(ROOT/"docs/evidence/ux-f20/controllers"))
from owned import android,tree,tap_native,scroll_app,focused_window,NativeTreeUnavailable

android.EVIDENCE=ROOT/"docs/evidence/ux-f21"
