cmake_minimum_required(VERSION 3.22.1)
project("phosh-native")

find_library(log-lib log)
find_library(android-lib android)

# Original Phosh display bridge
add_library(phosh-native SHARED native-lib.cpp)
target_link_libraries(phosh-native ${log-lib} ${android-lib})

# Terminal backend (libneoterm)
add_library(neoterm SHARED neoterm.cpp)
target_link_libraries(neoterm ${log-lib})
