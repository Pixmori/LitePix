# LitePix R8 / ProGuard rules
# Consumer rules from kotlinx-serialization, androidx.exifinterface, and Navigation 3 are merged automatically.
# The release omits this JNI payload. Fail the build if anything needs it again.
-checkdiscard class androidx.graphics.path.**
-checkdiscard class androidx.compose.ui.graphics.AndroidPathIterator*
