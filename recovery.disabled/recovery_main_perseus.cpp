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

#include <android-base/logging.h>
#include <android-base/properties.h>

#include "recovery.h"
#include "recovery_main.h"
#include "twrp_ui.h"
#include "twrp_device_perseus.h"
#include "multirom.h"

class PerseusRecoveryUI : public TwrpUI {
 public:
  PerseusRecoveryUI() : TwrpUI() {
    // Perseus-specific UI initialization
    SetDeviceName("Xiaomi Mi MIX 3 (Perseus)");
    SetDeviceCodename("perseus");
    SetRecoveryVersion("TWRP 3.7.0_12-perseus");
  }

  void Init() override {
    TwrpUI::Init();
    
    // Set Perseus-specific display properties
    SetScreenDensity(440);
    SetScreenSize(1080, 2248);
    
    // Initialize Perseus-specific hardware
    InitializePerseusHardware();
  }

 private:
  void InitializePerseusHardware() {
    // Set brightness path
    android::base::SetProperty("tw.brightness_path", 
        "/sys/class/backlight/panel0-backlight/brightness");
    android::base::SetProperty("tw.max_brightness", "255");
    android::base::SetProperty("tw.default_brightness", "80");
    
    // Set battery path
    android::base::SetProperty("tw.battery_path", "/sys/class/power_supply/battery");
    
    // Set CPU temperature path
    android::base::SetProperty("tw.cpu_temp_path", 
        "/sys/devices/virtual/thermal/thermal_zone0/temp");
    
    // Set vibration path
    android::base::SetProperty("tw.vibration_path", 
        "/sys/class/timed_output/vibrator/enable");
    
    // Configure input blacklist
    android::base::SetProperty("tw.input_blacklist", "hbtp_vm");
    
    // Set storage paths
    android::base::SetProperty("tw.internal_storage_path", "/data/media/0");
    android::base::SetProperty("tw.external_storage_path", "/external_sd");
    
    LOG(INFO) << "Perseus hardware initialized";
  }
};

Device* make_device() {
  return new TwrpDevicePerseus(new PerseusRecoveryUI());
}

int main(int argc, char** argv) {
  // Set device properties
  android::base::SetProperty("ro.twrp.device", "perseus");
  android::base::SetProperty("ro.twrp.version", "3.7.0_12-perseus");
  android::base::SetProperty("ro.twrp.build.date", __DATE__);
  
  // Initialize logging
  android::base::InitLogging(argv, &android::base::StderrLogger);
  
  LOG(INFO) << "Starting TWRP Recovery for Perseus";
  LOG(INFO) << "Version: 3.7.0_12-perseus";
  LOG(INFO) << "Build Date: " << __DATE__ << " " << __TIME__;
  
  // Create device instance
  std::unique_ptr<Device> device(make_device());
  if (!device) {
    LOG(ERROR) << "Failed to create device instance";
    return 1;
  }
  
  // Initialize MultiROM if enabled
  #ifdef TW_INCLUDE_MULTIROM
  LOG(INFO) << "Initializing MultiROM support";
  MultiROM multirom;
  if (multirom.Initialize()) {
    LOG(INFO) << "MultiROM initialized successfully";
    
    // Set up MultiROM callbacks
    multirom.SetProgressCallback([](const std::string& operation, float progress) {
      LOG(INFO) << "MultiROM: " << operation << " (" << (int)(progress * 100) << "%)";
    });
    
    multirom.SetStatusCallback([](const std::string& message, bool error) {
      if (error) {
        LOG(ERROR) << "MultiROM: " << message;
      } else {
        LOG(INFO) << "MultiROM: " << message;
      }
    });
    
    // Scan for existing ROMs
    multirom.ScanROMs();
    auto roms = multirom.GetROMs();
    LOG(INFO) << "Found " << roms.size() << " ROMs";
    
    for (const auto& rom : roms) {
      LOG(INFO) << "ROM: " << rom.name << " (" << rom.type << ") - " 
                << (rom.bootable ? "bootable" : "not bootable");
    }
  } else {
    LOG(WARNING) << "Failed to initialize MultiROM";
  }
  #endif
  
  // Start recovery
  LOG(INFO) << "Starting recovery main loop";
  return recovery_main(argc, argv, device.get());
}

// Override recovery main to use our custom device
extern "C" int recovery_main(int argc, char** argv, Device* device) {
  // Set up recovery environment
  LOG(INFO) << "Setting up recovery environment for Perseus";
  
  // Initialize device-specific features
  TwrpDevicePerseus* perseus_device = static_cast<TwrpDevicePerseus*>(device);
  if (perseus_device) {
    perseus_device->InitializePerseusSpecific();
    LOG(INFO) << "Perseus-specific initialization completed";
  }
  
  // Call the original recovery main
  return start_recovery(device, {argv, argv + argc});
}
