# TRDrone 구현 보고서

## 구성

| 파일/경로 (`src/main/kotlin/kr/terre/drone/` 기준) | 역할 |
|---|---|
| `TRDrone.kt` | HQBukkitPlugin 상속 |
| `module/DroneModule.kt` | Setup에서 파일 읽기·패킷 리스너·공용 작업 시작, Teardown에서 정리 |
| `command/DroneCommand.kt` | HQ 어노테이션 명령어와 권한 |
| `config/SettingConfig.kt` / `registry/SettingRegistry.kt` | 디스크 재로드, 검증 완료 후 설정 교체, 메시지 출력 |
| `data/DroneItem.kt` / `storage/DroneItemStorage.kt` | 등록 아이템 복제/정규화, NBT 저장, 임시 파일 교체 |
| `registry/DroneRegistry.kt` | UUID 세션, 패킷 스레드용 읽기 맵, 오류 큐 |
| `service/DroneItemService.kt` | isSimilar + ID + 모델 경로/CMD 검증 |
| `service/DroneAdminService.kt` | 저장 성공 후 등록 적용, 지급, 리로드 |
| `service/DroneService.kt` | 변신·해제, 단일 ItemDisplay, 위치/시선 동기화, 종료 정리 |
| `service/AppearanceService.kt` | 표시 패킷 복제, 몸체/장비 숨김, 현재 서버 상태 복원 |
| `service/TabNameTagService.kt` | 기존 숨김 상태 기록, TAB reload 감지/재적용/복원 |
| `service/MagicCosmeticsVisibility.kt` | 설치된 경우 관찰자별 치장 숨김/재표시 API 연동. 본인의 치장은 유지 |
| `listener/DroneListener.kt` / `util/TickGate.kt` | 우클릭 중복 차단, 죽음/퇴장/IA reload/청크 정리 |

## 처리 흐름

등록: 주 손 clone → 빈손/ItemsAdder 검사 → 수량 1 → YAML 임시 파일에 NBT 저장 → 파일 교체 성공 → 기존 변신 해제 → 등록 메모리 갱신 → 완료 메시지.

변신: 등록 아이템 일치 → 주 손·동일 틱·쿨타임 확인 → 권한/월드/상태 검사 → 세션 등록 → TAB 숨김 → ItemDisplay 생성 → 현재 장비/메타데이터 재전송. 도중 실패 시 모델 제거와 TAB·외형 복원을 각각 시도합니다.

해제: 패킷용 세션부터 제거 → ItemDisplay 제거 → TAB 복원 → 실제 서버 플래그와 현재 장비 재전송. 과거 인벤토리나 과거 포션 상태로 덮어쓰지 않습니다.

## 모델과 게임플레이

- 매 틱 활성 세션의 위치·yaw·pitch를 확인하고 바뀐 경우 ItemDisplay translation/rotation을 2틱간 보간합니다. 8블록 이상 이탈하거나 월드를 바꾸면 표시 엔티티 중심을 다시 잡습니다. ItemDisplay transform 모드는 NONE이며 크기는 0.45배입니다.
- 프로펠러 애니메이션은 기존 리소스팩이 담당합니다. 새로운 이미지/모델/회전 작업은 만들지 않았습니다.
- 인간 몸체/갑옷의 실제 데이터를 바꾸지 않습니다. 장비 교체 후 송신되는 패킷도 처리합니다. 아이템 소비, 비행, 게임모드, 속도, 충돌 설정 변경은 없습니다.
- 손 아이템은 기본 표시를 유지합니다. 등록 아이템의 우클릭은 변신 기능에 사용하므로 해당 클릭의 일반 블록/아이템 사용만 차단합니다.
- 기존 투명화/vanish를 서버에서 취소하지 않습니다. 다른 플레이어가 원래 볼 수 없는 대상의 표시 엔티티도 숨깁니다. vanish 가시성 재확인은 최대 10틱 주기이며 순간 노출 가능성은 실제 연동 테스트 대상입니다.
- 본인에게는 표시 엔티티를 보내지 않습니다. 바닐라 서버는 F5 시점 전환을 전달받지 못하므로 이 설정은 1인칭과 3인칭에 함께 적용됩니다. 설정으로 본인 표시를 켤 수 있습니다.
- 본인의 엔티티 메타데이터와 장비는 변경하지 않습니다. 다른 관찰자에게만 투명화/장비 숨김을 적용하며 신규 추적 시 다시 동기화합니다.
- MagicCosmetics 2.9.1의 가상 가방·풍선은 관찰자별 `remove(Player)` / `spawn(Player)`, Bukkit 엔티티로 확인되는 모델은 `hideEntity` / `showEntity`를 사용합니다. 모자·보조 손은 장비 패킷에서 처리합니다. 전역 치장 숨김이나 실제 착용 상태 변경은 하지 않습니다. 각 치장 렌더러의 서버 내 동작은 미검증입니다.

## 성능과 저장

상시 작업은 하나이고 매 틱 전체 플레이어/블록을 검색하지 않습니다. 활성 변신 세션만 순회합니다. TAB/표시 가시성 확인은 10틱마다 활성 사용자가 있는 월드의 플레이어를 대상으로 실행합니다. ProtocolLib 훅은 metadata/equipment 두 패킷에서 entityId 맵 조회로 대상 여부를 판별합니다.

시작 때 로드된 엔티티, 이후 EntitiesLoadEvent에서 본 플러그인 마커가 있는 잔여 ItemDisplay만 제거합니다. 새 엔티티는 persistent=false입니다. 강제 JVM 종료나 다른 플러그인과의 엔티티 동시 조작은 실서버 확인이 필요합니다.

등록 파일은 관리자의 적용 명령에서만 쓰므로 복잡한 주기 저장 작업은 없습니다. 초기 로딩 중 손상 파일은 빈 값으로 덮어쓰지 않고 오류로 활성화를 중단합니다. 리로드 오류는 기존 메모리 등록/설정을 유지합니다. 단, 오류 발생 전에 HQ 설정 객체가 디스크를 읽었더라도 실제 기능은 검증 완료된 SettingRegistry를 참조합니다.

## 범위

plugin.yml commands, PlayerCommandPreprocessEvent, 별도 메시지 파일, 관리 GUI, 비행 기능은 추가하지 않았습니다. 의존 플러그인/스텁을 산출 JAR에 포함하지 않습니다. GitHub 커밋·푸시·PR은 하지 않았습니다.

컴파일 성공과 실게임 검증은 다릅니다. 실제 검증 범위와 남은 항목은 TEST_REPORT_KO.md를 참고하세요.
