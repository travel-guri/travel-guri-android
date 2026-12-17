# 떠나구리 화면 수정 목록 · 2026-12-17

[졸프 Figma](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=0-1) Page 1의 최상위 프레임 49개 중 현재 화면·상태 45개를 아래에 묶었다. 이전 버전 2개와 출처·가이드 각 1개는 구현 수에서 제외했다. 근거는 Figma 레이어와 문구, 첨부한 게시물 화면, 앞서 확인한 에뮬레이터 화면, Android 연결 모드와 서버 코드다. 전 화면을 기기에서 실행한 결과는 아니다.

## 먼저 고칠 구조

MainActivity.kt의 connected 분기는 계기판과 ConnectedDriving 또는 ConnectedTripScreen을 그린 뒤 반환한다. 아래쪽 5개 탭과 ScreenBoard 등 기존 목업의 세부 화면은 이 경로에서 자동으로 보이지 않는다. 레이아웃을 재사용하되 목업의 고정 여행·작성자·사진·좋아요 수를 연결 화면에 넣지 않는다.

**첨부한 강릉 게시글은 현재 응답을 다 표시하고 있다.** ConnectedBoard.kt의 상세와 서버 community/PostController.java의 Post에는 게시 시각·제목·거리·주행 시간·요약과 식별자·내 글 여부만 있다. ‘3곳, 5장’은 요약 문장이다. 장소 배열이나 사진 파일은 내려오지 않는다. [FR 06](../../mvp-fr-plan.md#fr-06--리캡-공유-및-게시판-조회-p0-fr-05-이후)의 공개 제한과 일치한다.

## P0 · 다음 시연 전에 수정할 화면

| 화면과 Figma 번호 | 현재 불편 | 수정 및 완료 기준 |
|---|---|---|
| 공통 탐색 · 02~06 | 여행 목록, 관리 버튼, 시연 도구가 한 줄에 몰리고 게시물의 목록 버튼 위로 시스템 아이콘이 겹친다. | 주차 화면의 지도·캘린더·리캡·게시판 위치를 고정한다. 캐릭터는 실제 연결 뒤 노출한다. 시연 불러오기와 새로고침은 보조 메뉴로 옮긴다. 상태 표시줄과 제스처 영역을 피하고 뒤로 가면 선택 여행·날짜·목록 페이지가 유지돼야 한다. |
| 게시판 목록 · 06, 04.3 | 글마다 제목·수치·시각이 같은 모양의 행으로 반복된다. | Figma의 가로 카드 목록으로 바꾼다. 제목, 요약 일부, 거리와 시간, 게시 시각, 내 글 표시, 상세 보기 순으로 정리한다. 공개 표지가 없으면 브랜드 일러스트를 쓰고 공유 직후 해당 글을 강조한다. |
| 게시물 상세 · 06.1~06.3 | 넓은 카드 왼쪽에 글과 공유 해제만 있고 코스를 살펴볼 방법이 없다. | 당장은 내용 높이에 맞춘 상세 카드에 제목, 게시 시각, 거리·시간 두 지표, 요약을 배치한다. ‘지도와 사진은 공개되지 않았어요’로 범위를 알린다. 내 글의 해제는 더보기로 옮기고 확인을 유지한다. 다른 기기에는 해제를 숨긴다. 아래의 공개 코스 확장과 구분한다. |
| 리캡 · 04, 가평·양평 리캡 | 표지 한 장과 텍스트 목록에 그친다. | 제목과 기간, 거리·주행·방문·사진 네 지표, 방문 순서별 사진 카드, 사진 추가와 공유를 한 화면에 둔다. 본인 여행의 지도·사진 데이터로 집계하고 제외 방문과 미매칭 사진을 구분한다. |
| 리캡 상세 · 04 방문지 4종, 순간 2종 | 방문별로 사진을 넘겨 보기 어렵다. | 카드에서 장소명·방문 시간·사진 수·이전/다음·리캡 복귀를 제공한다. 0장이면 해당 장소 사진 추가로 연결한다. 비·야간 등은 실제 근거가 있을 때만 표시한다. |
| 공유 확인·완료 · 04.1, 04.3 | 인라인 확인 후 결과를 게시판에서 다시 찾아야 한다. | 실제 공개 필드를 미리 보여 주고 취소·공유를 구분한다. 성공하면 내 글 보기로 연결한다. 재공유는 같은 글을 갱신하고 실패 시 입력과 리캡을 유지한다. |
| 여행 지도 · 02, 03.7~03.8 | 여행 목록과 편집이 지도를 압박한다. | 여행 선택을 접을 수 있게 하고 지도와 방문 순서를 중심에 둔다. 기존 확대·축소와 썸네일은 유지한다. 목록 번호·사진 수와 선택 핀을 맞춘다. |
| 방문지 상세 · 02.1~02.4, 가평·양평 4종 | 방문 목록은 편집, 핀은 사진 관리로 분리돼 있다. | 두 진입점을 같은 상세 패널로 연결한다. 지도 이동, 이름, 도착·출발, 연결 사진과 장수를 표시하고 수정·제외는 보조 동작으로 둔다. 같은 위치에 5장이면 대표 한 장과 전체 장수를 표시한다. |
| 추가·수정 · 앱 추가 화면 | 중앙 핀은 있지만 도착·출발을 ISO 문자열로 입력한다. | 핀을 유지하고 한국 시간 날짜·시간 선택기를 쓴다. 여행 범위와 출발 순서를 검증한다. 취소하면 변경 전 위치와 이름을 복원한다. |
| 캘린더 · 03, 03.1~03.2, 03.4~03.6 | 여행명 막대는 있으나 오른쪽은 시작 시각과 제목 버튼 위주다. 긴 제목이 잘리고 3번째 일정은 격자에서 보이지 않는다. | 연보라색 연속 막대를 유지한다. 넘친 건수는 +N으로 표시하고 오른쪽에 전체 제목, 기간, 경로 미리보기, 거리·시간·사진 수, 지도와 리캡 버튼을 둔다. 빈 날짜·월 이동·주말과 월말을 넘는 여행을 확인한다. |

## P1 · 여행 전후 흐름

| 화면 | 수정 및 완료 기준 |
|---|---|
| 01.1 시작 확인 | 즉시 시작 대신 기록 범위 안내와 취소·기록 시작을 둔다. 위치를 기다리는 경우 이유를 보여 주고 중복 시작을 막는다. |
| 01 주행 중 | 현재 거리·동기화 문구 위주인 화면에 여행명, 기록 상태, 큰 거리와 경과 시간을 구분한다. 주행 중 게시판·사진·편집을 숨긴다. 실제 경로 안내가 없으면 예시 내비 지시를 표시하지 않는다. |
| 01.2 주차 후 복귀 | 주차 이벤트 기록과 별도로 주행에서 주차로 바뀔 때 진행 중 여행에 한해 기록 계속·종료 선택을 한 번 보여 준다. 재출발 시 닫는다. |
| 01.3~01.4 생성 중·완성 | 종료 후 동기화 중, 리캡 생성 중, 생성 완료, 실패를 구분한다. 경로와 요약을 먼저 보여 주고 완료 시 리캡 보기, 실패 시 재시도를 제공한다. |
| 02.5, 04.2 사진 추가 | 현재 QR 발급·만료·재발급과 사진 연결 기능을 유지한다. 지도와 리캡에서 같은 안내를 열고 업로드 후 썸네일과 장수를 갱신한다. 미매칭 사진을 방문에 연결하고 원래 화면으로 돌아오게 한다. |

## 별도 개발이 필요한 시안

1. **06.1~06.3 공개 코스 상세**가 Figma 재현의 핵심이다. ScreenBoard.kt의 700×430 상세에서 왼쪽 330은 지도, 오른쪽 370은 제목·작성자·거리·시간·방문 수·순서·동작이다. 공개 동의 화면과 서버 응답을 함께 바꾼다. 선택한 장소와 순서만으로 코스를 구성하고 원본 GPS와 집 위치는 공개하지 않는다. 사진은 선택한 공개용 파생본만 쓰고 EXIF를 제거한다. 기존 글은 재동의 전까지 텍스트로 유지한다. 해제 후 공개 이미지 접근도 차단한다.
2. **06 반응·저장, 06.4~06.6 경유지 추가**는 사용자별 저장·반응 상태와 내비 연동이 필요하다. 장소 순서·예상 시간·총거리 확인 후 취소·안내 시작을 제공한다. 실제 전달 성공 전에는 ‘추가했어요’를 표시하지 않는다.
3. **05 캐릭터, 05.1 획득, 05.2 도감**은 연결 모드에서 접근할 수 없다. 레벨과 누적 거리, 보유 도토리, 부위별 장착·미리보기, 획득 근거와 도감 잠금 상태, 관련 코스 연결 순으로 작업한다. FR 07~08은 확장 범위다. 이전 캐릭터 시안, 구형 코인, 제휴 쿠폰은 제외한다.

## 검수 순서

- 강릉 시연 여행에서 지도 → 방문지 → 사진 → 리캡 → 공유 → 내 게시글 → 목록까지 같은 제목·거리·시간을 유지한다. 7.198 km와 13분 30초처럼 화면마다 다른 정밀도는 한 규칙으로 통일한다.
- 기기 B에서 공개 범위를 확인하고 기기 A에서 해제한 뒤 B의 목록과 열린 상세 모두에서 사라지는지 본다. 네트워크 오류와 해제된 글을 구분한다.
- 사진 0장, 같은 장소 여러 장, QR 만료, 지도 연결 실패, 리캡 생성 실패를 각각 점검한다.
- 한 날짜 3개 여행, 토~월 여행, 월말~월초 여행, 빈 달, 긴 제목을 확인한다. 휴대폰 가로 화면과 차량 1200×560에서 상단 버튼과 하단 동작을 확인한다.
- 디자인 가이드 기준으로 화면 제목 30, 카드 제목 24, 핵심 수치 20, 소제목 16, 본문·버튼 14, 설명 13, 캡션 12를 적용하고 휴대폰 축소 시 가독성을 별도로 확인한다.

## Figma 프레임 바로가기

- [01 · 주행 중](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-24)
- [02 · 여행 지도](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-126)
- [03 · 여행 캘린더](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-213)
- [04 · 여행 리캡](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-363)
- [05 · 캐릭터](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-435)
- [06 · 리캡 게시판](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-691)
- [01.1 · 새 여행 시작 확인](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-744)
- [01.2 · 주차 후 기록 복귀](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-840)
- [02.1 · 방문지 선택 · 안목 커피거리](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-935)
- [02.2 · 방문지 선택 · 경포대 해변](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1024)
- [02.3 · 방문지 선택 · 초당 순두부 마을](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1113)
- [02.4 · 방문지 선택 · 주문진 수산시장](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1202)
- [02.5 · 사진 추가 안내](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1291)
- [04.2 · 사진 더 추가](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1387)
- [03.1 · 가평 주말 드라이브 선택](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1468)
- [03.2 · 양평 당일치기 선택](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1619)
- [03.4 · 기록 없는 날짜](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1770)
- [03.5 · 9월 이동](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-1922)
- [03.6 · 11월 이동](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2076)
- [06.1 · 게시글 상세 · 속초 바다 드라이브](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2232)
- [06.2 · 게시글 상세 · 전주 한옥마을 당일치기](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2295)
- [06.3 · 게시글 상세 · 남해 독일마을 1박 2일](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2358)
- [03.7 · 가평 주말 드라이브 지도](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2421)
- [03 · 자라섬 방문지 상세](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2513)
- [03 · 가평역 방문지 상세](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2610)
- [03.8 · 양평 당일치기 지도](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2709)
- [03 · 두물머리 방문지 상세](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2801)
- [03 · 세미원 방문지 상세](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2898)
- [03 · 가평 주말 드라이브 리캡](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-2997)
- [03 · 양평 당일치기 리캡](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3157)
- [04.1 · 리캡 공유 확인](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3317)
- [04.3 · 공유 완료 · 게시판](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3397)
- [04 · 리캡 상세 · 1 · 안목 커피거리](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3452)
- [04 · 리캡 상세 · 2 · 경포대 해변](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3533)
- [04 · 리캡 상세 · 3 · 초당 순두부 마을](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3614)
- [04 · 리캡 상세 · 4 · 주문진 수산시장](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3695)
- [04 · 리캡 상세 · 비 오는 영동고속도로](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3773)
- [04 · 리캡 상세 · 첫 야간 드라이브](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3851)
- [(이전 버전) 05 · 귀엽구리 미리보기](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-3929)
- [(이전 버전) 05 · 맛있구리 미리보기](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=1-4207)
- [이미지·지도 출처](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=10-2)
- [01.4 · 리캡 완성](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=18-1317)
- [01.3 · 리캡 생성 중](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=19-1317)
- [디자인 가이드 · 떠나구리](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=27-2750)
- [06.4 · 경유지 추가 · 속초 바다 드라이브](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=43-3302)
- [06.5 · 경유지 추가 · 전주 한옥마을 당일치기](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=43-3848)
- [06.6 · 경유지 추가 · 남해 독일마을 1박 2일](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=43-4390)
- [05.1 · 새 아이템 획득](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=57-4635)
- [05.2 · 여행 기념품 도감](https://www.figma.com/design/Cg4floKlrDZcvvD63K1zcK/Untitled?node-id=57-4813)
