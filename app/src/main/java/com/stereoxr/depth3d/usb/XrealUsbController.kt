package com.stereoxr.depth3d.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class XrealUsbSnapshot(
    val connected: Boolean,
    val modelName: String,
    val statusMessage: String,
    val permissionGranted: Boolean
)

/**
 * Automatic XREAL USB detection & permission controller for XREAL Air / Air 2 / Air 2 Pro /
 * Air 2 Ultra / XREAL One (VID 0x3318).
 *
 * - Automatically calls UsbManager.requestPermission() once per attach when an XREAL device
 *   is detected without permission.
 * - Uses ContextCompat.RECEIVER_NOT_EXPORTED for Android 14+ (API 34+) safety.
 * - Uses explicit PendingIntent with FLAG_MUTABLE on API 31+ as required for USB broadcasts.
 */
class XrealUsbController(
    private val context: Context,
    private val onStateChanged: (XrealUsbSnapshot) -> Unit,
    private val onPermissionNewlyGranted: () -> Unit = {}
) : Closeable {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private var receiverRegistered = false
    private var pendingMode3d: Boolean? = null
    private var lastAutoPromptedDeviceName: String? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val target = pendingMode3d
                    pendingMode3d = null
                    if (granted) {
                        if (target != null) {
                            applyDisplayMode(target)
                        } else {
                            onStateChanged(snapshot())
                        }
                        onPermissionNewlyGranted()
                    } else {
                        onStateChanged(
                            snapshot(
                                overrideMessage = "USB permission denied — hold brightness + on glasses for 3D SBS"
                            )
                        )
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    lastAutoPromptedDeviceName = null
                    checkAndAutoPrompt()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    lastAutoPromptedDeviceName = null
                    onStateChanged(snapshot())
                }
            }
        }
    }

    fun start() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_USB_PERMISSION)
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
            ContextCompat.registerReceiver(
                context,
                usbReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        checkAndAutoPrompt()
    }

    /**
     * Checks currently connected USB devices and automatically shows the Android USB
     * permission dialog once if an XREAL headset is attached without permission.
     */
    fun checkAndAutoPrompt() {
        val device = findXrealDevice()
        if (device == null) {
            onStateChanged(snapshot())
            return
        }
        val manager = usbManager ?: return
        if (manager.hasPermission(device)) {
            onStateChanged(snapshot())
            return
        }
        if (lastAutoPromptedDeviceName != device.deviceName) {
            lastAutoPromptedDeviceName = device.deviceName
            requestPermissionForDevice(device, manager)
            onStateChanged(
                snapshot(overrideMessage = "Allow USB access to enable 2D / H-SBS / F-SBS switching")
            )
        } else {
            onStateChanged(snapshot())
        }
    }

    fun snapshot(overrideMessage: String? = null): XrealUsbSnapshot {
        val device = findXrealDevice()
        if (device == null) {
            return XrealUsbSnapshot(
                connected = false,
                modelName = "No Glasses",
                statusMessage = overrideMessage ?: "Plug in XREAL glasses via USB-C",
                permissionGranted = false
            )
        }
        val granted = usbManager?.hasPermission(device) == true
        val model = describeModel(device)
        val msg = overrideMessage ?: if (granted) {
            "$model ready (USB control active)"
        } else {
            "$model detected (tap a mode to allow USB)"
        }
        return XrealUsbSnapshot(
            connected = true,
            modelName = model,
            statusMessage = msg,
            permissionGranted = granted
        )
    }

    fun setDisplayMode(enable3dSbs: Boolean): XrealUsbSnapshot {
        val device = findXrealDevice() ?: return snapshot(
            overrideMessage = "No XREAL USB device — hold brightness + on glasses for SBS"
        )
        val manager = usbManager ?: return snapshot(
            overrideMessage = "USB Host unavailable — hold brightness + on glasses for SBS"
        )

        if (!manager.hasPermission(device)) {
            pendingMode3d = enable3dSbs
            requestPermissionForDevice(device, manager)
            return snapshot(overrideMessage = "Requesting USB permission for ${describeModel(device)}...")
        }

        return applyDisplayMode(enable3dSbs)
    }

    private fun requestPermissionForDevice(device: UsbDevice, manager: UsbManager) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(
            context,
            USB_PERMISSION_REQ_CODE,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            flags
        )
        runCatching {
            manager.requestPermission(device, pi)
        }
    }

    private fun applyDisplayMode(enable3dSbs: Boolean): XrealUsbSnapshot {
        val device = findXrealDevice() ?: return snapshot()
        val manager = usbManager ?: return snapshot()

        val sent = runCatching {
            val connection = manager.openDevice(device) ?: return@runCatching false
            try {
                for (i in 0 until device.interfaceCount) {
                    val intf = device.getInterface(i)
                    val isCandidate = intf.interfaceClass == UsbConstants.USB_CLASS_HID ||
                        intf.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC
                    if (!isCandidate) continue

                    val outEndpoint = (0 until intf.endpointCount)
                        .map { intf.getEndpoint(it) }
                        .firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }
                        ?: continue

                    if (!connection.claimInterface(intf, true)) continue
                    try {
                        val packet = buildDisplayModePacket(enable3dSbs)
                        val transferred = connection.bulkTransfer(outEndpoint, packet, packet.size, 300)
                        if (transferred > 0) return@runCatching true
                    } finally {
                        connection.releaseInterface(intf)
                    }
                }
                false
            } finally {
                connection.close()
            }
        }.getOrDefault(false)

        val modeLabel = if (enable3dSbs) "3D SBS" else "2D"
        val msg = if (sent) {
            "Switched ${describeModel(device)} to $modeLabel via USB"
        } else {
            "USB switch ignored by firmware — hold brightness + on glasses for $modeLabel"
        }
        val state = snapshot(overrideMessage = msg)
        onStateChanged(state)
        return state
    }

    private fun buildDisplayModePacket(enable3dSbs: Boolean): ByteArray {
        val buf = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0xFD.toByte())
        buf.put(0x00.toByte())
        buf.putShort(0x0008.toShort())
        buf.putShort(0x0008.toShort())
        buf.put(if (enable3dSbs) 0x03.toByte() else 0x01.toByte())
        return buf.array()
    }

    private fun findXrealDevice(): UsbDevice? {
        val devices = usbManager?.deviceList?.values ?: return null
        return devices.firstOrNull { dev ->
            dev.vendorId == XREAL_VENDOR_ID ||
                dev.productName.orEmpty().contains("XREAL", ignoreCase = true) ||
                dev.productName.orEmpty().contains("Nreal", ignoreCase = true)
        }
    }

    private fun describeModel(device: UsbDevice): String {
        return when (device.productId) {
            PID_AIR -> "XREAL Air"
            PID_AIR_2 -> "XREAL Air 2"
            PID_AIR_2_PRO -> "XREAL Air 2 Pro"
            PID_AIR_2_ULTRA -> "XREAL Air 2 Ultra"
            PID_XREAL_ONE, PID_XREAL_ONE_PRO -> "XREAL One"
            else -> device.productName?.takeIf { it.isNotBlank() } ?: "XREAL Glasses"
        }
    }

    override fun close() {
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(usbReceiver) }
            receiverRegistered = false
        }
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.stereoxr.depth3d.action.USB_PERMISSION"
        private const val USB_PERMISSION_REQ_CODE = 5109

        const val XREAL_VENDOR_ID = 0x3318
        const val PID_AIR = 0x0424
        const val PID_AIR_2_ULTRA = 0x0426
        const val PID_AIR_2 = 0x0428
        const val PID_AIR_2_PRO = 0x0429
        const val PID_XREAL_ONE = 0x0435
        const val PID_XREAL_ONE_PRO = 0x0436
    }
}
