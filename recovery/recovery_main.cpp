/*
 * Copyright (C) 2025 The LineageOS Project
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

#include <android-base/logging.h>
#include <android-base/properties.h>

#include "recovery_ui/device.h"
#include "twrp_device_perseus.h"
#include "nethunter/nethunter_ui.h"

// Perseus-specific UI: sets correct screen dimensions and hardware paths
// before the recovery framework initialises the display.
class PerseusRecoveryUI : public nethunter::NetHunterUI {
 public:
  PerseusRecoveryUI() : nethunter::NetHunterUI() {}

  bool Init(const std::string& locale) override {
    // Set Perseus hardware paths as Android properties so TWRP internals
    // (brightness, battery widgets, etc.) pick them up during Init().
    android::base::SetProperty("tw.brightness_path",
        "/sys/class/backlight/panel0-backlight/brightness");
    android::base::SetProperty("tw.max_brightness", "255");
    android::base::SetProperty("tw.default_brightness", "80");
    android::base::SetProperty("tw.battery_path",
        "/sys/class/power_supply/battery");
    android::base::SetProperty("tw.cpu_temp_path",
        "/sys/devices/virtual/thermal/thermal_zone0/temp");
    android::base::SetProperty("tw.vibration_path",
        "/sys/class/timed_output/vibrator/enable");
    android::base::SetProperty("tw.input_blacklist", "hbtp_vm");
    android::base::SetProperty("tw.internal_storage_path", "/data/media/0");
    android::base::SetProperty("tw.external_storage_path", "/external_sd");

    if (!nethunter::NetHunterUI::Init(locale)) return false;

    // Apply Perseus screen geometry now that the base is initialised.
    SetDeviceName("Xiaomi Mi MIX 3");
    SetDeviceCodename("perseus");
    SetRecoveryVersion("TWRP 3.7.0_12-perseus");
    SetScreenSize(1080, 2248);
    SetScreenDensity(440);

    LOG(INFO) << "PerseusRecoveryUI: initialised ("
              << GetScreenWidth() << "x" << GetScreenHeight()
              << " @ " << GetScreenDensity() << " dpi)";
    return true;
  }
};

extern "C" Device* make_device() {
  return new TwrpDevicePerseus(new PerseusRecoveryUI());
}
