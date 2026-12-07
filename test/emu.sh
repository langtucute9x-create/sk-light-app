#!/bin/bash
# Chạy trong máy ảo Android trên GitHub Actions: cài SK Driver (vừa build) và SK Light (bản phát hành), mở từng màn, chụp ảnh, ghi log.
# Ảnh và log được đẩy lên nhánh emu-shots để xem lại. Không phải bài kiểm tra đạt / trượt: chỉ để nhìn.
set -x
mkdir -p shots
D=vn.sklight.driver; L=vn.sklight.app
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }
pip install -q pillow >/dev/null 2>&1; nohup python3 test/mjpeg.py >/dev/null 2>&1 & SRV=$!; sleep 2
# Dùng bản có x86_64. Bộ nhận diện (MediaPipe) không có bản x86_64, còn bản ARM chạy qua lớp dịch mã của máy ảo thì làm app tự thoát
# (đã thử 28/11), nên trong máy ảo KHÔNG có nhận diện: chỉ kiểm tra giao diện, nguồn hình, chạy nền, liên kết SK Light.
adb install -r driver-x86.apk > shots/install.txt 2>&1
adb install -r sk-light.apk >> shots/install.txt 2>&1
adb shell getprop ro.product.cpu.abilist >> shots/install.txt
for p in CAMERA ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $D android.permission.$p; done
adb logcat -c
adb shell am start -n $D/.MainActivity
shot 01-driver-lai-xe 25
S=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); A=${S%x*}; B=${S#*x}
if [ "$A" -gt "$B" ]; then W=$A; H=$B; else W=$B; H=$A; fi     # app luôn chạy ngang
echo "man hinh $S -> ngang ${W}x${H}" > shots/info.txt
U() { echo $(( $1 * H / 720 )); }
# nguồn hình: máy chủ MJPEG giả trên máy chạy (máy ảo thấy máy chạy ở 10.0.2.2)
adb shell am start -n $D/.MainActivity --ei src 1 --es url http://10.0.2.2:8099/
shot 02-driver-mjpeg-10s 10
shot 03-driver-mjpeg-20s 10
# nút Cài đặt (góc dưới phải) và Cân chỉnh (góc dưới trái) của màn Lái xe
adb shell input tap $(( W - $(U 85) )) $(( H - $(U 52) )); shot 04-driver-cai-dat 3
adb shell input swipe $(( W / 2 )) $(( H * 3 / 4 )) $(( W / 2 )) $(( H / 4 )) 400; shot 05-driver-cai-dat-duoi 2
adb shell input swipe $(( W / 2 )) $(( H * 3 / 4 )) $(( W / 2 )) $(( H / 4 )) 400; shot 05b-driver-cai-dat-cuoi 2
adb shell input keyevent BACK; sleep 2
adb shell input tap $(U 85) $(( H - $(U 52) )); shot 06-driver-can-chinh 3
adb shell input keyevent BACK; sleep 2
adb shell dumpsys activity services $D | grep -E "ServiceRecord|isForeground" | head -6 >> shots/info.txt
# SK Light (màn dọc 1080x2400): bỏ qua bảng xin quyền, sang trang Khoảng cách xem khung chiếu SK Driver và thẻ Mô phỏng
for p in BLUETOOTH_SCAN BLUETOOTH_CONNECT ACCESS_FINE_LOCATION POST_NOTIFICATIONS RECORD_AUDIO; do adb shell pm grant $L android.permission.$p; done
adb shell am start -n $L/.MainActivity
shot 07-light-mo-dau 12
adb shell input tap 540 2160; shot 08-light-sau-de-sau 4
adb shell input keyevent BACK; shot 09-light-sau-back 3
adb shell input tap 972 115; shot 10-light-khoang-cach 8
adb shell input swipe 540 1800 540 700 500; shot 11-light-mo-phong 3
adb shell input swipe 540 1800 540 700 500; shot 12-light-duoi 3
adb shell input swipe 540 1800 540 700 500; shot 13-light-duoi-nua 3
adb logcat -d -b crash > shots/crash.txt
adb logcat -d | grep -iE "sklight|FATAL|AndroidRuntime|mediapipe|tflite|UnsatisfiedLink|DriverService|ShareService" | grep -v "CameraValidator\|No available camera" | tail -300 > shots/log.txt
ls -la shots
kill $SRV 2>/dev/null; exit 0
