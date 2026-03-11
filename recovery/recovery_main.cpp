/*
 * Copyright (C) 2025 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

#include "recovery_ui/device.h"
#include "recovery_ui/screen_ui.h"
#include "nethunter/nethunter_ui.h"

class PerseusDevice : public Device {
 public:
  PerseusDevice(RecoveryUI* ui) : Device(ui) {}

  int HandleMenuKey(int key_code, bool visible) override {
    if (!visible) {
      if (key_code == KEY_POWER) {
        return kInvokeItem;
      }
    }
    return Device::HandleMenuKey(key_code, visible);
  }
};

extern "C" Device* make_device() {
  return new PerseusDevice(new nethunter::NetHunterUI());
}
