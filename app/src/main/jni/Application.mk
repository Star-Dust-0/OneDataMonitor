APP_ABI := all
# Android 15 devices can use 16 KB memory pages; the native library has to be
# linked for them, or Play rejects the app and it fails to load on those devices.
APP_LDFLAGS := -Wl,-z,max-page-size=16384
