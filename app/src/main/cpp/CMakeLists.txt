cmake_minimum_required(VERSION 3.10)
project(txpty C)
add_library(txpty SHARED ptycore.c ptyjni.c)
target_link_options(txpty PRIVATE -Wl,-z,max-page-size=16384)
