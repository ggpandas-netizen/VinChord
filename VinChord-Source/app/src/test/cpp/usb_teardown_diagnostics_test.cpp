#include "../../main/cpp/usb_teardown_diagnostics.h"

#include <cassert>
#include <cerrno>
#include <iostream>
#include <string>

using namespace vinchord;

static void testCleanRebindReportsAcceptableAndPreservesVolumeNote() {
    UsbTeardownDiagnostics d{};
    d.altResetAttempted = true; d.altResetOk = true;
    d.streamReleaseAttempted = true; d.streamReleaseOk = true;
    d.streamConnectAttempted = true; d.streamConnectOk = true;
    d.ctrlReleaseAttempted = true; d.ctrlReleaseOk = true;
    d.ctrlConnectAttempted = true; d.ctrlConnectOk = true;
    d.volumeRestoreNote = "vol_restored_orig_unmuted_rebound";

    assert(d.isKernelRebindAcceptable());
    assert(d.formatCleanupNote(-10, -11) == "vol_restored_orig_unmuted_rebound");
}

static void testEbusyConnectClassifiedAsAlreadyConnectedAndAcceptable() {
    UsbTeardownDiagnostics d{};
    d.streamReleaseAttempted = true; d.streamReleaseOk = true;
    d.streamConnectAttempted = true; d.streamConnectOk = false; d.streamConnectErrno = EBUSY;
    d.volumeRestoreNote = "vol_restored_orig_unmuted_rebound";

    assert(d.isKernelRebindAcceptable());
    assert(d.formatCleanupNote(-10, -11) == "vol_restored_orig_unmuted_rebound_already_connected");
}

static void testFailedReleaseOrConnectNeverClaimsRebound() {
    UsbTeardownDiagnostics d{};
    d.altResetAttempted = true; d.altResetOk = true;
    d.streamReleaseAttempted = true; d.streamReleaseOk = false; d.streamReleaseErrno = EINVAL;
    d.streamConnectAttempted = true; d.streamConnectOk = false; d.streamConnectErrno = ENODEV;
    d.volumeRestoreNote = "vol_restored_orig_unmuted_rebound";

    assert(!d.isKernelRebindAcceptable());
    const std::string note = d.formatCleanupNote(-10, -11);
    assert(note.find("rebind_failed(") == 0);
    assert(note.find("sRel=err" + std::to_string(EINVAL)) != std::string::npos);
    assert(note.find("sConn=err" + std::to_string(ENODEV)) != std::string::npos);
}

static void testEnodevAndEbadfSkipRebindExplicitly() {
    UsbTeardownDiagnostics enodev{};
    enodev.terminalStatus = -10;
    assert(enodev.formatCleanupNote(-10, -11) == "skipped_rebind_enodev");

    UsbTeardownDiagnostics ebadf{};
    ebadf.terminalStatus = -11;
    assert(ebadf.formatCleanupNote(-10, -11) == "skipped_rebind_ebadf");
}

int main() {
    testCleanRebindReportsAcceptableAndPreservesVolumeNote();
    testEbusyConnectClassifiedAsAlreadyConnectedAndAcceptable();
    testFailedReleaseOrConnectNeverClaimsRebound();
    testEnodevAndEbadfSkipRebindExplicitly();
    std::cout << "ALL 4 Build 76 UsbTeardownDiagnostics C++17 Unit Tests PASSED!" << std::endl;
    return 0;
}
