if(NOT ANDROID OR NOT TARGET transcribe)
    message(FATAL_ERROR "Expected the standalone Android transcribe.cpp build")
endif()

add_library(vaultsawt SHARED "${SALDOVAULT_SAWT_BRIDGE}")
target_link_libraries(vaultsawt PRIVATE transcribe)
target_link_options(vaultsawt PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-z,max-page-size=16384")
