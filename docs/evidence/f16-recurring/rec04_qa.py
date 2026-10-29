"""Bound REC-04 native evidence to the owned AVD and exact source/APK bytes."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

if sys.flags.optimize:
    raise SystemExit("Run without -O: native acceptance guards use assertions")

ROOT = Path(__file__).resolve().parents[3]
EVIDENCE = ROOT / "docs/evidence/f16-recurring"
ADB = ["C:/Users/User/AppData/Local/Android/Sdk/platform-tools/adb.exe", "-s", "emulator-18820"]
PACKAGE = "com.saldovault.app"
METHODS = ["partialPaymentsKeepOverdueRemainderAndExactPrincipalChargesAndCash",
           "correctingOneAllocationPreservesPrefixNamedOtherAllocationAndHistory",
           "matchedPaymentCorrectionPreservesOriginalBankEvidenceAndOtherPayments",
           "invalidAmountsConflictingRetriesAndFuturePaymentsRollbackExactly",
           "balanceOverflowRollsBackSettlementAndMatchedReclassification",
           "loanAndMortgageUseTheirOwnLiabilityAndNeverCreatePrincipalExpense",
           "ordinaryBillsPostAndReverseExactMinorUnitsInEverySupportedCurrency",
           "distinctOccurrenceAndPaymentPairsCannotSilentlyShareASettlementJournal",
           "legacyAliasesIncludingVoidedHistoryCannotReverseAnotherAllocation",
           "unrelatedJournalCannotBeReusedOrCorrectedAsAnInstallment",
           "malformedLegacyAllocationCannotReverseDifferentEconomicsAndArchivedDestinationsStillCorrect",
           "reservedReclassificationIdentityRejectsManualAndMatchedSettlement",
           "reservedCorrectionIdentityCannotSkipInstallmentReversal",
           "reservedMatchedRestorationIdentityCannotSkipBankDebit",
           "matchedCorrectionRejectsUnrelatedMissingAndSharedEvidencePointers",
           "matchedCorrectionRejectsTamperedReclassificationEconomics",
           "correctionRejectsAnInstallmentAlreadyReversedUnderAnotherIdentity",
           "matchedCorrectionRejectsAdditionalBankReversalOwnership"]


def adb(*args, timeout=60):
    return subprocess.run(ADB + list(args), check=True, capture_output=True, timeout=timeout).stdout


assert len(sys.argv) == 3 and sys.argv[1] in ("allocation", "regression")
mode, label = sys.argv[1:]
assert re.fullmatch(r"rec04-[a-z0-9-]{1,24}", label)
assert not (EVIDENCE / (label + ".log")).exists()
assert adb("emu", "avd", "name").decode().splitlines()[0].strip() == "SaldoVault_Recurring_API36"
assert adb("shell", "getprop", "ro.boot.qemu.avd_name").strip() == b"SaldoVault_Recurring_API36"
runner = "com.saldovault.app.test/com.saldovault.app.VaultTestRunner"
assert ("instrumentation:" + runner) in adb("shell", "pm", "list", "instrumentation").decode()
paths = ["app/build/outputs/apk/debug/app-x86_64-debug.apk",
         "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
         "app/src/main/java/com/saldovault/app/integration/Planning.kt",
         "app/src/main/java/com/saldovault/app/data/VaultRepository.kt",
         "core/src/main/kotlin/com/saldovault/core/Recurrence.kt",
         "core/src/main/kotlin/com/saldovault/core/Ledger.kt",
         "app/src/androidTest/java/com/saldovault/app/RecurringAllocationTest.kt",
         "app/src/androidTest/java/com/saldovault/app/PaymentEvidenceTest.kt",
         "app/src/androidTest/java/com/saldovault/app/RecurringPlanningTest.kt",
         "app/src/androidTest/java/com/saldovault/app/PersistenceTest.kt",
         "docs/evidence/f16-recurring/rec04_qa.py"]
pins = {path: hashlib.sha256((ROOT / path).read_bytes()).hexdigest() for path in paths}
(EVIDENCE / (label + "-sha256.json")).write_text(json.dumps(pins, indent=2) + "\n", encoding="utf8")
adb("install", "-r", str(ROOT / paths[0]), timeout=120)
adb("install", "-r", str(ROOT / paths[1]), timeout=120)
selection = PACKAGE + ".RecurringAllocationTest" if mode == "allocation" else ",".join(
    PACKAGE + name for name in [".PaymentEvidenceTest", ".RecurringPlanningTest",
                               ".PersistenceTest#mortgagePrincipalReducesDebtAndCorrectionReopensInstallment"])
if mode == "allocation":
    for method in METHODS:
        assert adb("exec-out", "run-as", PACKAGE, "sh", "-c",
                   "test ! -e files/qa-rec04-" + method + ".json && echo absent").strip() == b"absent"
raw = adb("shell", "am", "instrument", "-w", "-r", "-e", "class", selection, runner, timeout=480)
(EVIDENCE / (label + ".log")).write_bytes(raw)
print(raw.decode(errors="replace")[-2200:])
cleanup = []
if mode == "allocation":
    for method in METHODS:
        remote = "files/qa-rec04-" + method + ".json"
        data = adb("exec-out", "run-as", PACKAGE, "cat", remote)
        receipt = json.loads(data)
        assert all(receipt[field] for field in ["privateDatabaseRemoved", "memoryKeyCleared", "keyNeverPersisted", "actualWalletUnchanged"])
        assert receipt["actualWalletBefore"] == receipt["actualWalletAfter"]
        assert re.fullmatch(r"rec04-[a-f0-9-]{36}\.db", receipt["privateDatabase"])
        for suffix in ["", "-wal", "-shm", "-journal"]:
            assert adb("exec-out", "run-as", PACKAGE, "sh", "-c",
                       "test ! -e databases/" + receipt["privateDatabase"] + suffix + " && echo absent").strip() == b"absent"
        (EVIDENCE / (label + "-" + method + "-cleanup.json")).write_bytes(data)
        adb("exec-out", "run-as", PACKAGE, "rm", remote)
        assert adb("exec-out", "run-as", PACKAGE, "sh", "-c", "test ! -e " + remote + " && echo absent").strip() == b"absent"
        cleanup.append(receipt)
subprocess.run([sys.executable, str(ROOT / "scripts/summarize_android.py"), str(EVIDENCE / (label + ".log")),
                "--output", str(EVIDENCE / (label + ".json"))], check=True)
result = json.loads((EVIDENCE / (label + ".json")).read_bytes())
assert result["runner_completed"] and (mode != "allocation" or result["completed_cases"] == len(METHODS))
assert all(hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == sha for path, sha in pins.items())
(EVIDENCE / (label + "-device.json")).write_text(json.dumps({"serial": "emulator-18820",
    "avd": "SaldoVault_Recurring_API36", "runner": runner, "privateCleanup": cleanup,
    "sourceAndApkUnchangedDuringRun": True, "settingsAndPermissionsMutated": False}, indent=2) + "\n", encoding="utf8")
sys.exit(0 if result["all_passed"] else 1)
