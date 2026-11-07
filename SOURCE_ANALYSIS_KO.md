# TRDrone 소스 분석 및 구현 대응

구현 전 확인한 저장소의 실제 파일을 기준으로 작성했습니다. README만을 근거로 API를 추측하지 않았습니다. 아래에서 `src/`는 각 저장소 루트 기준입니다. 작업 재개 과정에서 분석 문서를 재구성했으며, 최종 코드와 대응 관계를 다시 점검했습니다.

## 기존 TR 플러그인

| 저장소 · 실제 파일 | 확인한 방식 | TRDrone 반영 / 가져오지 않은 부분 |
|---|---|---|
| [TRCosmetics](https://github.com/ca1ebo/TRCosmetics): `src/main/kotlin/kr/terre/cosmetics/listener/CosmeticItemListener.kt`, `service/TickClock.kt` | CustomStack 식별, LAST/ignoreCancelled=false, 주 손·보조 손 분리, 현재 틱과 아이템/블록 사용 결과 제어 | `DroneListener`, `TickGate`, `DroneItemService`. 실제 ItemsAdder JAR로 확인. 코스메틱 소비·장착 로직 및 api-reference 스텁은 미포함 |
| TRCosmetics: `command/CosmeticsCommand.kt`, `TRCosmetics.kt`, `build.gradle.kts`, `src/main/resources/plugin.yml` | HQBukkitPlugin, HQ 명령어/인자 라벨, 의존성 분리 | 동일한 어노테이션 등록. 명령어 전처리 리스너나 plugin.yml commands 항목 없음 |
| [TRInventorySaveTicket](https://github.com/ca1ebo/TRInventorySaveTicket/tree/4c3ab777d776459f6a8117e036bd450aad97eb09): `src/main/kotlin/kr/terre/ticket/command/AdminCommand.kt`, `config/ItemConfig.kt`, `listener/TicketInteractListener.kt`, `HQInventorySaveTicket.kt` | 손 아이템 clone, 수량 1, isSimilar, 등록/지급 | `DroneAdminService`, `DroneItem`. 메모리 재적용만 하는 load 경로 대신 실제 파일 reload 사용. 티켓 소비 및 명령어 우회 로직 미포함 |
| [TRHidden](https://github.com/ca1ebo/TRHidden/tree/8e16f80559f83fa18f96a491763cca68ca1eee9e): `src/main/kotlin/kr/terre/hidden/command/HiddenCommand.kt`, `registry/HiddenRegistry.kt`, `json/HiddenJson.kt`, `gson/ItemStackTypeAdapter.kt`, `config/SettingConfig.kt` | 복제, 수량 정규화, isSimilar, 임시 파일·원자 교체, 저장 성공 후 상태 반영, Base64 ItemStack, 실제 config.reload | `DroneItemStorage`는 Paper NBT 바이트를 YAML에 Base64 저장. 단일 관리자 등록이므로 복잡한 revision/비동기 저장 체계는 가져오지 않음 |
| [TRRandomBox](https://github.com/ca1ebo/TRRandomBox/tree/960f70e91f74c273d71868cb92b14beaa6a47e65): `src/main/kotlin/kr/terre/randombox/command/RandomBoxAdminCommand.kt`, `data/RandomBox.kt`, `data/ItemStackWrapper.kt`, `registry/RandomBoxRegistry.kt`, `listener/RandomBoxListener.kt`, `service/RandomBoxViewService.kt`, `build.gradle.kts` | Command/Service/Registry 역할 분리, 아이템 복제·메타 비교, HQ 주입 | 패키지 및 컴포넌트 역할 유지. 확률/보상/랜덤박스 데이터는 가져오지 않음 |
| [TRSmelting](https://github.com/ca1ebo/TRSmelting/tree/649136a8942ab922218c06ccea41b56902be21d6): `src/main/kotlin/kr/terre/smelting/service/SmeltingViewService.kt`, `view/SmeltingItemSettingView.kt` | 닫기 이후 BukkitMain 및 bukkitDelay(1)로 화면 전환 | 이벤트 안의 GUI 재진입 위험 확인. 이번 기능에는 GUI 자체가 없음. 메인 스레드 명령어/스케줄러로 엔티티 조작 |
| [TRChoiceBox](https://github.com/ca1ebo/TRChoiceBox): 제공 소스 `src/main/kotlin/kr/terre/choicebox/view/ChoiceBoxSettingView.kt` | 기존 인벤토리 닫기·지연 화면 전환 | GUI를 새로 만들거나 수동 이벤트 우회하지 않음 |
| [TRTowny](https://github.com/ca1ebo/TRTowny/tree/0f28ace09d2d4fb594bd678d6a6b83766fe8c013): `src/main/kotlin/kr/terre/towny/config/SettingConfig.kt`, `src/main/resources/config.yml` | world-setting 목록, HQ 설정 로드·colorize | 동일한 `world-setting` 목록 형식. 빈 목록은 모두 허용 |

## HQFramework

[확인한 main 소스](https://github.com/HQService/HQFramework/tree/a57b277c62eeeba5f8fd34beb2e0d1fc4376a95f)와 제공된 실제 JAR을 별도로 확인했습니다.

| 파일/클래스 | 확인 사항 / 반영 |
|---|---|
| `modules/bukkit-core/src/main/kotlin/kr/hqservice/framework/bukkit/core/HQBukkitPlugin.kt` | final onEnable/onDisable, 설정 초기화와 컴포넌트 생명주기. TRDrone은 상속만 하고 Module의 Setup/Teardown 사용 |
| `modules/bukkit-command`의 `Command.kt`, `CommandExecutor.kt`, `handler/CommandAnnotationHandler.kt` | 어노테이션으로 루트 명령어 동적 등록·기본 가이드 생성. suspend 실행과 일반 메서드 실행 경로 구분. 아이템/엔티티 명령어는 일반 fun 사용 |
| `modules/bukkit-core`의 `listener/Listener.kt`, `Subscribe.kt`, `HandleOrder.kt`, `handler/ListenerAnnotationHandler.kt`, `service/ListenerService.kt` | 자동 이벤트 등록 및 우선순위/ignoreCancelled 전달. 별도 Bukkit 리스너 중복 등록 없음 |
| `modules/bukkit-inventory`의 `container/HQContainer.kt` | 이전 화면이 HQContainer일 때 다음 틱 open. 무관한 GUI를 TRDrone에 추가하지 않음 |
| `modules/global-core`의 `component/registry/AbstractComponentRegistry.kt` | 컴포넌트 생성 및 의존성 해결, 종료 정리 |
| `modules/bukkit-core`의 `component/module/handler/ModuleAnnotationHandler.kt`, `scheduler/HQScheduler.kt`, `HQTask.kt`, `scheduler/bukkit/HQBukkitScheduler.kt` | Setup/Teardown과 `runTaskTimer(delay, period, task)` / task.cancel 실제 시그니처 |
| 실제 JAR의 `component/registry/registry/BukkitPluginScopedInstanceProvider` | javap로 Plugin, HQBukkitPlugin, HQYamlConfiguration 주입 제공 확인. 임의 PluginManager 생성자 주입 없음 |

## 실제 바이너리 및 버전 차이

- 지시서에는 HQFramework 1.0.2-SNAPSHOT이 기재되어 있지만, 제공된 `hqframework-bukkit-dist.jar`의 plugin.yml은 **2.0.1-SNAPSHOT**입니다. 이 파일의 실제 메서드를 사용했습니다. 1.0.2에서의 런타임 동작은 미검증입니다. 서버 파일이 다르면 서버에 설치한 JAR로 다시 빌드·테스트해야 합니다.
- 실제 ItemsAdder: **3.6.4-release-3**. `CustomStack.byItemStack/getInstance/getNamespacedID/getModelPath/getItemStack`, `ItemsAdderLoadDataEvent`를 확인했습니다. `hasCustomModelData()`를 먼저 검사합니다.
- TAB: [4.1.5 공식 태그](https://github.com/NEZNAMY/TAB/tree/4.1.5), 실제 4.1.5 JAR. `api/src/main/java/me/neznamy/tab/api/TabAPI.java`, `nametag/NameTagManager.java`, `event/EventBus.java`, `event/plugin/TabLoadEvent.java` 확인. `hideNameTag/showNameTag/hasHiddenNameTag` 사용. reload 뒤 manager/player 교체를 10틱마다 확인해 다시 숨깁니다.
- MagicCosmetics **2.9.1 실제 JAR**을 확인했습니다. `PlayerData.getPlayer(OfflinePlayer)`와 `cosmeticsInUse()`는 존재하지만, 공개 저장소의 최신 `Cosmetic.hide(Player)` / `spawn(Player)`는 2.9.1의 `Hat`에 존재하지 않습니다. 1.0.1은 `PlayerData.hideAllCosmetics()`로 전역 숨김을 했으므로 본인 F5 외형까지 숨겼습니다. 2.9.1의 `PlayerBag` 및 `PlayerBalloon`에는 관찰자별 `remove(Player)` / `spawn(Player)`가 있습니다. 모자·보조 손은 장비 패킷을 통해 관찰자별로 숨깁니다. 게임 내 동작은 미검증입니다.
- ProtocolLib: 제공된 **5.2.0-SNAPSHOT-679**. `WrappedDataValue`, `WrappedDataWatcher`, `PacketAdapter`, `slotStackPairLists`, `sendServerPacket`, `getEntityTrackers` 실제 JAR 시그니처 확인.
- Paper 목표: **1.20.1**, JVM 17. 더 새로운 ItemDisplay teleportDuration API는 사용하지 않습니다.
- [Paper 1.20.1 Display API](https://jd.papermc.io/paper/1.20.1/org/bukkit/entity/Display.html)에 위치 텔레포트 보간 API가 없고 변환 보간만 있습니다. 매 틱 텔레포트 대신 이동량을 transformation.translation에 넣고 2틱간 보간합니다. 원점이 8블록 이상 멀어지면 재배치합니다.
- 기존 소스의 Kotlin 버전과 별개로 이번 빌드는 Kotlin 1.9.24를 사용합니다. 의존 플러그인과 Kotlin 런타임은 합쳐 넣지 않습니다.

## 선택한 구조와 한계

등록은 clone/isSimilar와 ItemsAdder ID를 함께 검사합니다. 모델 경로와 CustomModelData의 일치 여부까지 서버에서 확인하지만, 클라이언트 리소스팩 안의 실제 텍스처 출력 성공은 서버 API만으로 검증할 수 없습니다.

인간 외형은 ProtocolLib의 송신 패킷만 복제하여 변경합니다. 서버의 투명화·장비 상태를 바꾸지 않고 해제 시 현재 서버 flags/장비를 재전송합니다. 모델은 단일 ItemDisplay이고 활성 세션만 매 틱 동기화합니다. 회전 텍스처·모델·ItemsAdder 리소스는 수정하지 않습니다.

TAB의 scoreboard-teams가 꺼져 네임태그 API가 없는 경우, 숨김 기능을 켠 상태에서는 변신을 롤백합니다. 관전자는 명시적으로 제한하며, 다른 플러그인과의 패킷 우선순위/네임태그 동시 제어, 투명 아군 표시, 클라이언트 1인칭 시야는 실제 서버 테스트 대상입니다.

카메라 F5 시점은 바닐라 서버 API로 감지할 수 없습니다. 본인의 1인칭 화면에서 드론을 확실히 가리려면 본인에게 ItemDisplay를 숨겨야 하므로 본인의 3인칭 화면에도 보이지 않습니다. 다른 플레이어에게는 정상 표시하도록 분리했습니다. 설정으로 본인 표시를 다시 켤 수 있습니다.
