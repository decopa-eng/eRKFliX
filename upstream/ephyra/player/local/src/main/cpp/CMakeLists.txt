cmake_minimum_required(VERSION 3.22.1)
project(erkvision_archive_fd LANGUAGES C)
add_library(erkvision_archive_fd SHARED archive_descriptor_flags.c)
target_compile_options(erkvision_archive_fd PRIVATE -Wall -Wextra -Werror)
