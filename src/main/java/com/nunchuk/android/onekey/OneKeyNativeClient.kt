package com.nunchuk.android.onekey

import android.os.Handler
import android.os.Looper
import com.nunchuk.android.exception.NCNativeException
import com.nunchuk.android.model.Wallet
import com.nunchuk.android.model.bridge.toBridge
import com.nunchuk.android.nativelib.LibNunchukAndroid

/**
 * Initialize Nunchuk first. Run session calls and handle returned steps on the handler's looper.
 * createSession delivers steps caused by a silent device to onTimeoutStep on the same looper.
 * For RECONNECT, reopen the transport and resume the same session without onDisconnected().
 * After failure or an unexpected disconnect, close the transport and create a fresh session.
 * Pass raw USB reports/BLE notifications to onData; never log PIN/passphrase writes.
 */
class OneKeyNativeClient(private val handler: Handler = Handler(Looper.getMainLooper())) {
    private val native = LibNunchukAndroid()
    private val timers = mutableMapOf<String, Runnable>()

    private fun checkLooper() {
        check(Looper.myLooper() == handler.looper) { "Call OneKey on the client's handler looper" }
    }

    private fun forgetSession(sessionId: String) {
        timers.remove(sessionId)?.let(handler::removeCallbacks)
    }

    private inline fun step(sessionId: String, action: () -> OneKeyStep): OneKeyStep {
        checkLooper()
        val timer = checkNotNull(timers[sessionId]) { "Create the OneKey session on this client first" }
        val result = action()
        when (result.type) {
            OneKeyStepType.WRITE, OneKeyStepType.AWAITING_USER, OneKeyStepType.RECONNECT -> {
                handler.removeCallbacks(timer)
                handler.postDelayed(timer, native.oneKeyRemainingTimeoutMs(sessionId))
            }
            OneKeyStepType.READ_MORE -> Unit
            OneKeyStepType.COMPLETE -> handler.removeCallbacks(timer)
            OneKeyStepType.FAILED -> forgetSession(sessionId)
        }
        return result
    }

    @Throws(NCNativeException::class)
    fun createSession(
        sessionId: String,
        transport: OneKeyTransport,
        onTimeoutStep: (OneKeyStep) -> Unit,
    ): OneKeyStep {
        checkLooper()
        forgetSession(sessionId)
        timers[sessionId] = Runnable {
            val next = try {
                step(sessionId) { native.oneKeyOnTimeout(sessionId) }
            } catch (error: NCNativeException) {
                forgetSession(sessionId)
                OneKeyStep(
                    OneKeyStepType.FAILED,
                    error = OneKeyError(OneKeyError.SESSION_LOST, error.message, 0),
                )
            }
            onTimeoutStep(next)
        }
        try {
            return step(sessionId) { native.oneKeyCreateSession(sessionId, transport) }
        } catch (error: Exception) {
            forgetSession(sessionId)
            throw error
        }
    }

    @Throws(NCNativeException::class)
    fun getMasterFingerprint(sessionId: String): OneKeyStep = step(sessionId) {
        native.oneKeyGetMasterFingerprint(sessionId)
    }

    @Throws(NCNativeException::class)
    fun enterPinOnDevice(sessionId: String): OneKeyStep = step(sessionId) {
        native.oneKeyEnterPinOnDevice(sessionId)
    }

    @Throws(NCNativeException::class)
    fun cancel(sessionId: String): OneKeyStep = step(sessionId) {
        native.oneKeyCancel(sessionId)
    }

    @Throws(NCNativeException::class)
    fun resume(sessionId: String): OneKeyStep = step(sessionId) {
        native.oneKeyResume(sessionId)
    }

    @Throws(NCNativeException::class)
    fun onDisconnected(sessionId: String): OneKeyStep {
        checkLooper()
        forgetSession(sessionId)
        return native.oneKeyOnDisconnected(sessionId)
    }

    @Throws(NCNativeException::class)
    fun getExtendedPublicKey(
        sessionId: String,
        derivationPath: String,
        checkOnDevice: Boolean = false,
    ): OneKeyStep = step(sessionId) {
        native.oneKeyGetExtendedPublicKey(sessionId, derivationPath, checkOnDevice)
    }

    @Throws(NCNativeException::class)
    fun providePin(sessionId: String, pin: String): OneKeyStep = step(sessionId) {
        native.oneKeyProvidePin(sessionId, pin)
    }

    @Throws(NCNativeException::class)
    fun enterPassphraseOnDevice(sessionId: String, attachToPin: Boolean = false): OneKeyStep = step(sessionId) {
        native.oneKeyEnterPassphraseOnDevice(sessionId, attachToPin)
    }

    @Throws(NCNativeException::class)
    fun onData(sessionId: String, data: ByteArray): OneKeyStep = step(sessionId) {
        native.oneKeyOnData(sessionId, data)
    }

    @Throws(NCNativeException::class)
    fun getWalletAddress(
        sessionId: String,
        wallet: Wallet,
        addressIndex: Int,
        checkOnDevice: Boolean = true,
        change: Boolean = false,
    ): OneKeyStep = step(sessionId) {
        native.oneKeyGetWalletAddress(sessionId, wallet.toBridge(), addressIndex, checkOnDevice, change)
    }

    @Throws(NCNativeException::class)
    fun signPsbt(sessionId: String, wallet: Wallet, psbt: String): OneKeyStep = step(sessionId) {
        native.oneKeySignPsbt(sessionId, wallet.toBridge(), psbt)
    }

    @Throws(NCNativeException::class)
    fun isInitialized(sessionId: String): Boolean =
        native.oneKeyIsInitialized(sessionId)

    @Throws(NCNativeException::class)
    fun getDeviceInfo(sessionId: String): OneKeyDeviceInfo =
        native.oneKeyGetDeviceInfo(sessionId)

    @Throws(NCNativeException::class)
    fun getExtendedPublicKeyResult(sessionId: String): String =
        native.oneKeyGetExtendedPublicKeyResult(sessionId)

    @Throws(NCNativeException::class)
    fun getMasterFingerprintResult(sessionId: String): String =
        native.oneKeyGetMasterFingerprintResult(sessionId)

    @Throws(NCNativeException::class)
    fun getWalletAddressResult(sessionId: String): String =
        native.oneKeyGetWalletAddressResult(sessionId)

    @Throws(NCNativeException::class)
    fun getMessageSignatureResult(sessionId: String): String =
        native.oneKeyGetMessageSignatureResult(sessionId)

    @Throws(NCNativeException::class)
    fun getSignPsbtResult(sessionId: String): String =
        native.oneKeyGetSignPsbtResult(sessionId)

    @Throws(NCNativeException::class)
    fun getWalletAddress(
        sessionId: String,
        walletContent: String,
        walletName: String,
        addressIndex: Int,
        checkOnDevice: Boolean = true,
        change: Boolean = false,
    ): OneKeyStep = step(sessionId) {
        native.oneKeyGetWalletAddressContent(sessionId, walletContent, walletName, addressIndex, checkOnDevice, change)
    }

    @Throws(NCNativeException::class)
    fun signPsbt(
        sessionId: String,
        walletContent: String,
        walletName: String,
        psbt: String,
    ): OneKeyStep = step(sessionId) {
        native.oneKeySignPsbtContent(sessionId, walletContent, walletName, psbt)
    }

    @Throws(NCNativeException::class)
    fun signMessage(sessionId: String, derivationPath: String, message: String): OneKeyStep = step(sessionId) {
        native.oneKeySignMessage(sessionId, derivationPath, message.toByteArray(Charsets.UTF_8))
    }

    @Throws(NCNativeException::class)
    fun providePassphrase(sessionId: String, passphrase: String): OneKeyStep {
        val bytes = passphrase.toByteArray(Charsets.UTF_8)
        return try {
            step(sessionId) { native.oneKeyProvidePassphrase(sessionId, bytes) }
        } finally {
            bytes.fill(0)
        }
    }
}
