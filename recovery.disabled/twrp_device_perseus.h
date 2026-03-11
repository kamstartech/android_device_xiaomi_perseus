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

#pragma once

#include <map>
#include <string>
#include <vector>

#include "twrp_device.h"

class TwrpDevicePerseus : public TwrpDevice {
 public:
  explicit TwrpDevicePerseus(RecoveryUI* ui);
  ~TwrpDevicePerseus() override = default;

  // Perseus-specific hardware control
  bool SetDisplayBrightness(const std::string& brightness);
  bool Vibrate(int duration_ms);
  int GetBatteryCapacity();
  std::string GetBatteryStatus();
  int GetCpuTemperature();

  // Hardware initialization
  void InitializePerseusSpecific();
  void ConfigurePerseusPartitions();
  void InitializePerseusHardware();

  // Touch screen configuration
  void InitializeTouchScreen();
  int GetTouchScreenWidth() const { return touch_screen_width_; }
  int GetTouchScreenHeight() const { return touch_screen_height_; }

  // Battery and thermal monitoring
  void InitializeBatteryMonitoring();
  void InitializeThermalMonitoring();

  // Vibration support
  bool InitializeVibration();
  bool HasVibration() const { return !vibration_path_.empty(); }

  // Perseus-specific partition paths
  std::string GetPartitionPath(const std::string& partition) const {
    auto it = partition_map_.find(partition);
    return (it != partition_map_.end()) ? it->second : "";
  }

  // Backup and wipe partition lists
  const std::vector<std::string>& GetBackupPartitions() const { return backup_partitions_; }
  const std::vector<std::string>& GetWipePartitions() const { return wipe_partitions_; }

 private:
  // Hardware paths and configuration
  std::string vibration_path_;
  std::string battery_path_;
  std::string battery_capacity_file_;
  std::string battery_status_file_;
  std::string battery_temp_file_;
  std::string cpu_temp_path_;
  
  // Touch screen configuration
  int touch_screen_width_;
  int touch_screen_height_;
  std::vector<std::string> touch_input_devices_;
  
  // Partition mapping
  std::map<std::string, std::string> partition_map_;
  std::vector<std::string> backup_partitions_;
  std::vector<std::string> wipe_partitions_;

  // Helper methods
  bool WriteToFile(const std::string& path, const std::string& content);
  bool ReadFromFile(const std::string& path, std::string* content);
  bool FileExists(const std::string& path);
};
