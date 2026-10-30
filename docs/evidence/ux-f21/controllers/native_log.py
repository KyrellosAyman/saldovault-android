"""Reject late native cleanup failures as well as the primary JUnit result."""
import re


def require_pass(raw):
    assert re.search(rb"INSTRUMENTATION_CODE: -1\s*$", raw), "Native invocation did not finish successfully"
    assert b"OK (1 test)" in raw, "Expected exactly one passing native test"
    assert not re.search(rb"FAILURES!!!|INSTRUMENTATION_FAILED|Caused by:|Suppressed:|TimeoutException|Process crashed", raw), "Native log contains an additional failure"


if __name__ == "__main__":
    good = b"OK (1 test)\n\nINSTRUMENTATION_CODE: -1\n"
    require_pass(good)
    for marker in (b"FAILURES!!!", b"INSTRUMENTATION_FAILED", b"Caused by:", b"Suppressed:", b"TimeoutException", b"Process crashed"):
        try:
            require_pass(marker + b"\n" + good)
        except AssertionError as error:
            assert "additional failure" in str(error)
        else:
            raise AssertionError(marker)
    print("Clean native summary accepted; six late-failure controls refused")
