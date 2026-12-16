#pragma once

#include <cerrno>
#include <cstdint>
#include <string>

namespace vinchord {

/**
 * Structured results of native USB teardown (alt=0 reset, USBDEVFS_RELEASEINTERFACE,
 * USBDEVFS_CONNECT kernel driver rebind, hardware volume restoration, and unmute).
 *
 * Prevents claiming "unmuted_and_rebound" when underlying USB ioctls actually failed.
 */
struct UsbTeardownDiagnostics {
    bool altResetAttempted = false;
    bool altResetOk = false;
    int altResetErrno = 0;

    bool streamReleaseAttempted = false;
    bool streamReleaseOk = false;
    int streamReleaseErrno = 0;

    bool streamConnectAttempted = false;
    bool streamConnectOk = false;
    int streamConnectErrno = 0;

    bool ctrlReleaseAttempted = false;
    bool ctrlReleaseOk = false;
    int ctrlReleaseErrno = 0;

    bool ctrlConnectAttempted = false;
    bool ctrlConnectOk = false;
    int ctrlConnectErrno = 0;

    bool unmuteAttempted = false;
    bool unmuteOk = false;

    std::string volumeRestoreNote = "unmuted_and_rebound";
    int terminalStatus = 0;
    int lastErrno = 0;

    static bool isConnectResultAcceptable(bool ok, int err) {
        // EBUSY on USBDEVFS_CONNECT means the kernel driver is already attached to this interface
        return ok || err == EBUSY;
    }

    bool isStreamRebindAcceptable() const {
        if (!streamReleaseAttempted && !streamConnectAttempted) return true;
        return streamReleaseOk && isConnectResultAcceptable(streamConnectOk, streamConnectErrno);
    }

    bool isCtrlRebindAcceptable() const {
        if (!ctrlReleaseAttempted && !ctrlConnectAttempted) return true;
        return ctrlReleaseOk && isConnectResultAcceptable(ctrlConnectOk, ctrlConnectErrno);
    }

    bool isKernelRebindAcceptable() const {
        return isStreamRebindAcceptable() && isCtrlRebindAcceptable();
    }

    std::string formatCleanupNote(int statusDeviceRemoved, int statusFdInvalid) const {
        if (terminalStatus == statusDeviceRemoved) {
            return "skipped_rebind_enodev";
        }
        if (terminalStatus == statusFdInvalid) {
            return "skipped_rebind_ebadf";
        }
        if (!isKernelRebindAcceptable()) {
            return "rebind_failed(alt=" + std::string(altResetOk ? "ok" : ("err" + std::to_string(altResetErrno))) +
                ",sRel=" + std::string(streamReleaseOk ? "ok" : ("err" + std::to_string(streamReleaseErrno))) +
                ",sConn=" + std::string(streamConnectOk ? "ok" : ("err" + std::to_string(streamConnectErrno))) +
                ",cRel=" + std::string(!ctrlReleaseAttempted ? "na" : (ctrlReleaseOk ? "ok" : ("err" + std::to_string(ctrlReleaseErrno)))) +
                ",cConn=" + std::string(!ctrlConnectAttempted ? "na" : (ctrlConnectOk ? "ok" : ("err" + std::to_string(ctrlConnectErrno)))) +
                ",vol=" + volumeRestoreNote + ")";
        }
        const bool alreadyConnected =
            (streamConnectAttempted && !streamConnectOk && streamConnectErrno == EBUSY) ||
            (ctrlConnectAttempted && !ctrlConnectOk && ctrlConnectErrno == EBUSY);
        if (alreadyConnected) {
            return volumeRestoreNote + "_already_connected";
        }
        return volumeRestoreNote;
    }
};

} // namespace vinchord
