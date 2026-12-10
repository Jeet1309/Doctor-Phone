package com.phonedoctor.plus.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector

fun checkIcon(id: Int): ImageVector = when (id) {
    0 -> Icons.Rounded.TouchApp
    1 -> Icons.Rounded.Gesture
    2 -> Icons.Rounded.Visibility
    3 -> Icons.Rounded.Headphones
    4 -> Icons.Rounded.VolumeUp
    5 -> Icons.Rounded.Call
    6 -> Icons.Rounded.Cable
    7 -> Icons.Rounded.ScreenRotation
    8 -> Icons.Rounded.RotateRight
    9 -> Icons.Rounded.Sensors
    10 -> Icons.Rounded.Explore
    11 -> Icons.Rounded.Storage
    12 -> Icons.Rounded.Memory
    13 -> Icons.Rounded.Verified
    14 -> Icons.Rounded.DeveloperBoard
    15, 16 -> Icons.Rounded.CameraAlt
    17 -> Icons.Rounded.Vibration
    18 -> Icons.Rounded.FlashOn
    19 -> Icons.Rounded.GpsFixed
    20 -> Icons.Rounded.SignalCellularAlt
    22 -> Icons.Rounded.Wifi
    24 -> Icons.Rounded.Bluetooth
    27 -> Icons.Rounded.Home
    29 -> Icons.Rounded.VolumeUp
    30 -> Icons.Rounded.PowerSettingsNew
    31 -> Icons.Rounded.PhoneInTalk
    32 -> Icons.Rounded.Thermostat
    33 -> Icons.Rounded.Opacity
    34 -> Icons.Rounded.Speed
    35 -> Icons.Rounded.DirectionsWalk
    36, 37 -> Icons.Rounded.Mic
    38 -> Icons.Rounded.Usb
    45 -> Icons.Rounded.WbSunny
    48 -> Icons.Rounded.Lock
    49 -> Icons.Rounded.Nfc
    52 -> Icons.Rounded.Fingerprint
    71 -> Icons.Rounded.Edit
    72 -> Icons.Rounded.Security
    else -> Icons.Rounded.Verified
}
