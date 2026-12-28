cmake_minimum_required(VERSION 3.22.1)
project("retouch_engine")

add_library(retouch_engine SHARED retouch_engine.cpp)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(retouch_engine ${log-lib} ${jnigraphics-lib})
