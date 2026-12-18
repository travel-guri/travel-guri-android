본 프로젝트는 건국대학교 컴퓨터공학부 졸업프로젝트1의 결과물임

# 떠나구리

차량의 실제 주행 경로와 여행 중 찍은 사진을 연결해 여행 리캡을 자동으로 만들어 주는 Pleos Connect 앱입니다.

기본 빌드는 운영 서버 `https://3.36.70.188`에 연결합니다. 예시 데이터를 사용하는 목업 모드는 `./gradlew :app:installDebug -PtravelGuriApiUrl=`로 설치합니다. 주행과 주차 화면은 Pleos Vehicle SDK의 기어 신호로 전환됩니다.

| 경로 | 내용 |
| --- | --- |
| `trip-recap-mockup/` | 떠나구리 Android 앱 (Kotlin, Jetpack Compose) |
| `tteonaguri-scenario-demo.mp4` | 에뮬레이터에서 녹화한 사용자 시나리오 영상 (84초) |
| `pleos-sample-vehicle-app/` | 참고용 Pleos Vehicle SDK 샘플 앱 |

## 실행 방법

Android Studio에서 `trip-recap-mockup` 폴더를 열고 Gradle JDK를 17 또는 21로 설정합니다. Android SDK 35를 설치하고 `app` 구성을 실행합니다.

카카오 지도를 사용하려면 `trip-recap-mockup/local.properties`에 `KAKAO_NATIVE_APP_KEY=<네이티브 앱 키>`를 추가하고, 카카오 개발자 콘솔에 패키지 `com.triprecap.mockup`과 빌드에 사용한 키 해시를 등록합니다. 키가 없으면 경로 도식으로 표시됩니다. 키와 로컬 설정 파일은 저장소에 포함되지 않습니다.

1. 일반 Android 에뮬레이터 또는 Pleos Connect 에뮬레이터를 실행합니다.
2. 앱을 빌드해 설치합니다.

   ```bash
   cd trip-recap-mockup
   ./gradlew :app:installDebug
   ```

3. 에뮬레이터 앱 목록에서 앱을 열거나 아래 명령으로 실행합니다.

   ```bash
   adb shell am start -n com.triprecap.mockup/.MainActivity
   ```

4. Pleos Connect에서는 기어를 바꿔 주행 화면과 주차 화면을 전환합니다. Pleos Virtual Console에서 직접 바꾸거나 아래 스크립트를 씁니다.

   ```bash
   ./tools/vc.sh gear Drive   # 주행 화면 (기록 상태만 표시)
   ./tools/vc.sh gear Park    # 주차 화면 (지도·캘린더·리캡·캐릭터·게시판)
   ```

[백엔드 저장소](https://github.com/Graduation-project1-team/travel-guri-server)에서 로컬 서버 실행 방법을 확인할 수 있습니다. 운영 서버의 개인 기록과 사진은 소스 코드에 포함되지 않습니다.

### 강릉 시연 여행 불러오기

휴대폰 디버그 모드에서는 강릉 예시 여행을 자동으로 불러옵니다. 사진은 자동으로 올리지 않습니다. 사진 추가 화면에서 QR을 발급해 직접 촬영한 사진을 올릴 수 있습니다.

디버그 게시판에는 Figma의 속초, 전주, 남해 예시 글이 표시됩니다. 이 글의 반응과 저장은 기기에만 기록됩니다.

- 공유는 자동으로 실행되지 않습니다. 시연 데이터임을 밝히고 필요한 경우에만 리캡에서 공유합니다.

### 시연 순서

1. 주차 상태에서 지도 탭의 "새 여행 시작" → "기록 시작"
2. 기어를 D로 변경: 주행 화면으로 바뀌고 주행 거리가 올라감
3. 기어를 P로 변경: "여행을 마칠까요?" 팝업 → "여행 종료" → 리캡 생성
4. "리캡 보기"에서 리캡 확인, 사진 추가(QR), 게시판 공유
5. 캘린더 탭에서 지난 여행을 골라 지도로 다시 보기

## Pleos 차량 앱과 여행 서버 연결

`trip-recap-mockup`을 Android Studio에서 연다. 차량 ID는 Pleos Vehicle SDK 2.3.2의 VIN 조회, 위치는 FusedLocation SDK 1.1.3, 차량 속도는 Pleos 개발 가이드가 안내하는 AAOS `PERF_VEHICLE_SPEED`를 사용한다. 위치 신뢰도 값은 서버의 미터 단위 정확도로 변환하지 않는다.

서버를 로컬에서 8080으로 실행한 후 Pleos 에뮬레이터용 APK를 빌드한다.

```bash
cd trip-recap-mockup
./gradlew :app:assembleDebug -PtravelGuriApiUrl=http://10.0.2.2:8080
```

다른 HTTPS 서버에 연결할 때는 `-PtravelGuriApiUrl=https://서버호스트`로 지정하고, 주차 후 앱에서 **위치 연결**을 눌러 Pleos 위치 권한을 허용한다. 현재 주소는 고정 IP가 아니므로 EC2 중지 후 다시 시작할 때는 주소를 확인하고 변경된 경우 앱도 다시 빌드한다.

- 차량 VIN 조회에 성공하면 설치 인증으로 서버에 등록한다. 차량별 설치 정보와 전송 대기 기록은 기기에 저장한다.
- 여행을 시작한 뒤 기어 신호에 따라 구간을 만들고, 유효한 위치를 기록한다. 중간에 주차하면 정차 근거가 될 위치를 계속 수집한다. 이동을 재개할 때 새 구간을 시작한다.
- 앱 화면이 활성화된 동안 위치를 수집한다. 연결이 끊겨도 기기에 기록하며 서버 응답을 받은 요청부터 전송 대기에서 제거한다. 앱을 다시 열면 저장된 기록을 이어서 보낸다.
- 여행 목록에서 실제 경로와 방문지를 볼 수 있고, 완료된 여행의 방문지를 추가·수정·제외할 수 있다. 경로 화면은 좌표 기반으로 경로와 방문점을 그린다.

[Pleos VIN API](https://document.pleos.ai/docs/pleos-only/connect-sdk-pleos/Vehicle/vehicle/ai.pleos.playground.vehicle.api/car-info/get-v-i-n-info) · [Pleos 위치 데이터 접근](https://document.pleos.ai/docs/pleos-only/connect-sdk-pleos/FusedLocation/location-data-access)

## 테스트 환경 및 필요한 설정

| 항목 | 값 |
| --- | --- |
| JDK | 17 또는 21 |
| Gradle / AGP | 8.10.2 / 8.8.2 (Gradle Wrapper 포함) |
| Kotlin / Compose BOM | 2.0.0 / 2024.04.01 |
| compileSdk / targetSdk / minSdk | 35 / 35 / 28 |
| Pleos Vehicle SDK | `ai.pleos.playground:Vehicle:2.3.2` |

필요한 설정은 다음과 같습니다.

- **Android SDK 경로**: `trip-recap-mockup/local.properties`에 `sdk.dir=<Android SDK 경로>`를 넣습니다. Android Studio로 열면 자동으로 만들어집니다. 이 파일은 저장소에 올리지 않습니다.
- **Vehicle SDK 저장소**: `https://nexus-playground.pleos.ai/repository/maven-releases/`에서 내려받습니다. `settings.gradle.kts`에 이미 등록되어 있어 따로 설정할 것은 없고, 빌드할 때 인터넷 연결만 필요합니다.
- **권한**: 기어 상태를 읽기 위해 `pleos.car.permission.CAR_DRIVE`를 사용합니다. 매니페스트에 선언되어 있습니다.
- **`tools/vc.sh`**: macOS/Linux용이며 `adb`, `curl`, `python3`가 필요합니다. `adb forward`로 에뮬레이터의 Virtual Console(8088 포트)에 연결합니다.

차량에서는 기어 신호를 확인하기 전까지 주행 화면을 유지합니다. 일반 휴대폰의 디버그 빌드는 주차 상태로 실행됩니다.

## 개발에 사용한 Pleos Connect 에뮬레이터 버전과 화면 규격

| 항목 | 값 |
| --- | --- |
| 에뮬레이터 | Pleos Connect 2.1.0 (시스템 이미지 `android-34/pleos_car_emulator`, arm64-v8a) |
| Android API | 34 |
| 화면 해상도 | 2560 × 1440 px, 가로 |
| 화면 밀도 | 160 dpi (mdpi) |
| 앱 표시 영역 | 약 1678 × 1208 px |

화면은 Figma 프레임 크기인 1200 × 560 기준으로 그리고, 앱 표시 영역에 맞춰 같은 비율로 확대합니다. 비율이 달라 남는 위아래 영역은 계기판 배경색으로 채웁니다.

## APK 파일 위치

직접 빌드하면 `trip-recap-mockup/app/build/outputs/apk/debug/app-debug.apk`에 만들어집니다.

```bash
cd trip-recap-mockup
./gradlew :app:assembleDebug
```

### 여행 사진 관리

연동 모드에서 주차 중 여행을 선택하고 **사진 추가 → 사진 추가용 QR 발급**을 누른다. 스마트폰에서 QR을 스캔해 JPEG/PNG를 올리면 사진 목록이 자동으로 갱신된다. QR 재발급 시 이전 링크가 만료된다. 서버의 PHOTO_PUBLIC_ORIGIN에는 스마트폰에서도 열리는 HTTPS 주소가 필요하다.

여행 종료 후 지도에서 방문 또는 카메라 핀을 누르면 연결 사진을 확인할 수 있다. 사진 관리의 미분류 필터에서 연결되지 않은 사진을 찾고 방문지를 선택하거나 연결을 해제할 수 있다. 차량 인증 정보는 QR에 넣지 않는다.
