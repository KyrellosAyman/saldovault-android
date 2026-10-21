# Development11 — keyboard layout and recovery-secret input

Implementation is pending compilation and runtime acceptance. No APK is released.

V10's owner-signed recovery review showed that the software keyboard could cover lower page actions. The active-window UiAutomator hierarchy still exposed the full-height app behind the keyboard; a tree-derived Restore tap consequently typed one extra character into the focused recovery field. The IME dump confirmed the overlay, and the character was removed before the successful restore. V11 applies IME padding to the shared Scaffold so its scrollable page and navigation fit above the keyboard.

Field previously used KeyboardType.Text even when its text was visually masked. The actual Android editor advertised inputType0x8001 with normal correction behavior. V11 requests KeyboardType.Password and disables autocorrection for recovery secrets. Single-line fields advertise Done and explicitly clear focus/hide the keyboard; multiline fields retain the normal multiline action. Existing text/label/cursor theme roles are preserved.

The new Android keyboard regression opens the real recovery field, waits for nonzero native IME insets, checks that navigation and the scrolled Restore action stay above the keyboard, then invokes Done and checks that it hides the keyboard without altering the23-character synthetic phrase. It covers English/Arabic and dark/light in one explicit case. The prior two external-return tests remain. Native editor input-type inspection follows after build.

Stable package com.saldovault.app, versionCode11/versionName0.1.0-dev.11, schema1 and pinned owner signer are unchanged apart from the monotonic app version. V10's151 JVM,9focused Android and successful owner-signed independent-key portable recovery remain version-specific. Native Drive OAuth and physical Samsung voice/SMS/latency/long-session acceptance remain open.
