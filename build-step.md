# 构建 APK
.\gradlew.bat assembleDebug

.\gradlew.bat --no-daemon clean assembleDebug --stacktrace

# 安装到连接的设备（需开启 USB 调试）
.\gradlew.bat installDebug


adb install -r app\build\outputs\apk\release\app-release.apk
adb uninstall com.example.baseapp1

# 查看日志（过滤你的应用标签）
adb logcat -s "YourTag"

# 列出连接的设备
adb devices

# 清理项目
.\gradlew.bat clean

powershell -Command adb shell am start -n com.example.RecoderTip/.MainActivity

.\gradlew.bat assembleRelease --no-daemon --max-workers=1

adb pair 192.168.1.3:43279
adb connect 192.168.1.3:37555
scrcpy.exe -s 192.168.1.3:35017









