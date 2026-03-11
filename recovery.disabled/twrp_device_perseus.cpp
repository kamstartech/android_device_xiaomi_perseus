/*
 * Copyright (C) 2025 Custom Recovery Project
 * Copyright (C) 2019-2025 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include "twrp_device_perseus.h"

#include <android-base/logging.h>
#include <android-base/properties.h>
#include <android-base/strings.h>

#include "recovery_ui/ui.h"
#include "twrp_ui/twrp_ui.h"

TwrpDevicePerseus::TwrpDevicePerseus(RecoveryUI* ui) : TwrpDevice(ui) {
    // Perseus-specific initialization
    InitializePerseusSpecific();
}

void TwrpDevicePerseus::InitializePerseusSpecific() {
    // Set device-specific properties
    android::base::SetProperty("ro.twrp.device", "perseus");
    android::base::SetProperty("ro.twrp.version", "3.7.0_12-perseus");
    
    // Configure Perseus-specific settings
    SetSetting("tw_brightness_path", "/sys/class/backlight/panel0-backlight/brightness");
    SetSetting("tw_max_brightness", "255");
    SetSetting("tw_default_brightness", "80");
    SetSetting("tw_battery_path", "/sys/class/power_supply/battery");
    SetSetting("tw_cpu_temp_path", "/sys/devices/virtual/thermal/thermal_zone0/temp");
    
    // Screen configuration
    SetSetting("tw_screen_width", "1080");
    SetSetting("tw_screen_height", "2248");
    SetSetting("tw_theme", "portrait_hdpi");
    
    // Input configuration
    SetSetting("tw_input_blacklist", "hbtp_vm");
    SetSetting("tw_touch_recovery", "1");
    SetSetting("tw_vibration", "1");
    
    // Storage configuration
    SetSetting("tw_internal_storage_path", "/data/media/0");
    SetSetting("tw_internal_storage_mount_point", "data");
    SetSetting("tw_external_storage_path", "/external_sd");
    SetSetting("tw_external_storage_mount_point", "external_sd");
    
    // Crypto configuration
    SetSetting("tw_include_crypto", "1");
    SetSetting("tw_include_fbe", "1");
    SetSetting("tw_crypto_use_system_vold", "1");
    SetSetting("tw_crypto_system_vold_mount", "/vendor");
    SetSetting("tw_crypto_system_vold_services", "qseecomd");
    
    // Perseus-specific partition configuration
    ConfigurePerseusPartitions();
    
    // Initialize hardware-specific features
    InitializePerseusHardware();
}

void TwrpDevicePerseus::ConfigurePerseusPartitions() {
    // Configure partition paths for Perseus
    partition_map_["/boot"] = "/dev/block/bootdevice/by-name/boot";
    partition_map_["/recovery"] = "/dev/block/bootdevice/by-name/recovery";
    partition_map_["/system"] = "/dev/block/mapper/system";
    partition_map_["/vendor"] = "/dev/block/mapper/vendor";
    partition_map_["/product"] = "/dev/block/mapper/product";
    partition_map_["/system_ext"] = "/dev/block/mapper/system_ext";
    partition_map_["/odm"] = "/dev/block/mapper/odm";
    partition_map_["/data"] = "/dev/block/bootdevice/by-name/userdata";
    partition_map_["/cache"] = "/dev/block/bootdevice/by-name/cache";
    partition_map_["/persist"] = "/dev/block/bootdevice/by-name/persist";
    partition_map_["/firmware"] = "/dev/block/bootdevice/by-name/modem";
    partition_map_["/misc"] = "/dev/block/bootdevice/by-name/misc";
    
    // Configure backup partitions
    backup_partitions_ = {
        "boot", "recovery", "system", "vendor", "product", 
        "system_ext", "odm", "data", "persist", "firmware"
    };
    
    // Configure wipe partitions
    wipe_partitions_ = {
        "system", "vendor", "product", "system_ext", "odm", 
        "data", "cache", "dalvik-cache"
    };
}

void TwrpDevicePerseus::InitializePerseusHardware() {
    // Initialize display brightness
    SetDisplayBrightness(GetSetting("tw_default_brightness", "80"));
    
    // Initialize vibration motor
    if (GetSetting("tw_vibration", "1") == "1") {
        InitializeVibration();
    }
    
    // Initialize touch screen
    InitializeTouchScreen();
    
    // Initialize battery monitoring
    InitializeBatteryMonitoring();
    
    // Initialize thermal monitoring
    InitializeThermalMonitoring();
}

bool TwrpDevicePerseus::SetDisplayBrightness(const std::string& brightness) {
    std::string brightness_path = GetSetting("tw_brightness_path", 
        "/sys/class/backlight/panel0-backlight/brightness");
    
    return WriteToFile(brightness_path, brightness);
}

bool TwrpDevicePerseus::InitializeVibration() {
    // Perseus uses standard Android vibration interface
    vibration_path_ = "/sys/class/timed_output/vibrator/enable";
    return FileExists(vibration_path_);
}

bool TwrpDevicePerseus::Vibrate(int duration_ms) {
    if (!vibration_path_.empty() && GetSetting("tw_vibration", "1") == "1") {
        return WriteToFile(vibration_path_, std::to_string(duration_ms));
    }
    return false;
}

void TwrpDevicePerseus::InitializeTouchScreen() {
    // Perseus touch screen configuration
    touch_screen_width_ = std::stoi(GetSetting("tw_screen_width", "1080"));
    touch_screen_height_ = std::stoi(GetSetting("tw_screen_height", "2248"));
    
    // Configure touch input devices
    touch_input_devices_ = {
        "/dev/input/event0",
        "/dev/input/event1",
        "/dev/input/event2"
    };
}

void TwrpDevicePerseus::InitializeBatteryMonitoring() {
    battery_path_ = GetSetting("tw_battery_path", "/sys/class/power_supply/battery");
    battery_capacity_file_ = battery_path_ + "/capacity";
    battery_status_file_ = battery_path_ + "/status";
    battery_temp_file_ = battery_path_ + "/temp";
}

void TwrpDevicePerseus::InitializeThermalMonitoring() {
    cpu_temp_path_ = GetSetting("tw_cpu_temp_path", 
        "/sys/devices/virtual/thermal/thermal_zone0/temp");
}

int TwrpDevicePerseus::GetBatteryCapacity() {
    std::string capacity_str;
    if (ReadFromFile(battery_capacity_file_, &capacity_str)) {
        return std::stoi(android::base::Trim(capacity_str));
    }
    return -1;
}

std::string TwrpDevicePerseus::GetBatteryStatus() {
    std::string status;
    if (ReadFromFile(battery_status_file_, &status)) {
        return android::base::Trim(status);
    }
    return "Unknown";
}

int TwrpDevicePerseus::GetCpuTemperature() {
    std::string temp_str;
    if (ReadFromFile(cpu_temp_path_, &temp_str)) {
        // Temperature is usually in millidegrees Celsius
        int temp_millidegrees = std::stoi(android::base::Trim(temp_str));
        return temp_millidegrees / 1000;
    }
    return -1;
}

bool TwrpDevicePerseus::WriteToFile(const std::string& path, const std::string& content) {
    return android::base::WriteStringToFile(content, path);
}

bool TwrpDevicePerseus::ReadFromFile(const std::string& path, std::string* content) {
    return android::base::ReadFileToString(path, content);
}

bool TwrpDevicePerseus::FileExists(const std::string& path) {
    return access(path.c_str(), F_OK) == 0;
}
