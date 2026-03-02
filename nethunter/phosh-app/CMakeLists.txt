cmake_minimum_required(VERSION 3.22.1)
project("phosh-native")

add_library(phosh-native SHARED native-lib.cpp)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(phosh-native ${log-lib} ${android-lib})
