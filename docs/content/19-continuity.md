# 航次与持久化内容

共 8 项。[总入口与评级口径](../CONTENT_IMPLEMENTATION_PLAN.md) · [按施工批次查询](BY_BATCH.md) · [按能力查询](BY_CAPABILITY.md)。

批次顺序为基础可用、完整功能、最终验收。F4/F5 的证据范围见最后一列。原作路径相对于 Content/。A/ 指模组客户端资源，D/ 指模组数据。

## 分类总验收

[批0（4）](BY_BATCH.md#work-0-cat-19) · [批1（1）](BY_BATCH.md#work-1-cat-19) · [批2（4）](BY_BATCH.md#work-2-cat-19) · [批3（2）](BY_BATCH.md#work-3-cat-19) · [批6（2）](BY_BATCH.md#work-6-cat-19)

最早在第 **6** 批核齐本类 8 个 ID。逐件核恢复时角色、船、物资、任务及账目一致。同时取得全部适用功能、合法获取、必要同步与保存的证据后方能签整类；有未决来源时保持待验。

已全部验收 1｜部分完成 4｜尚未实现 3｜待核实 0｜已批准延期或不适用 0。


<a id="gate-state"></a>

**记录操作前身份、位置、槽位、账目中本条持有的字段**

1. 记录操作前身份、位置、槽位、账目中本条持有的字段。
2. 经过本行指定转场／恢复再核两端值。
3. 重复请求、先后重连或中断时只提交一次。

## 长期记录

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-state-bank"></a>`state.bank`<br>**共享银行账目** · 工程 | 核结算收支<br>战役生命周期 | T2 Q8 R1 | CampaignSettlement、ROUND_3_STATIONS_SERVICES_MISSIONS 快捷 | F4 / — | 核多合同分录和重复抵港 | 0→2→2 · 前期 | 在共享银行账目场景完成「核结算收支」，两端核对多合同分录和重复抵港，重进一致<br>**部分完成** · [逐项操作](#gate-state)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [CampaignSettlement](../../src/main/java/com/opamb/barotrauma/campaign/CampaignSettlement.java)、[ROUND_3_STATIONS_SERVICES_MISSIONS](../../docs/ROUND_3_STATIONS_SERVICES_MISSIONS.md) 快捷 |
| <a id="c-state-flight"></a>`state.flight`<br>**出航人员与合同快照** · 工程 | 锁定同行人与合同<br>战役生命周期 | V1 V2 V8 R1 | CampaignManager、RoundState | F3 / — | 核离线角色和重复离港 | 0→2→2 · 开局 | 在出航人员与合同快照场景完成「锁定同行人与合同」，两端核对离线角色和重复离港，重进一致<br>**部分完成** · [逐项操作](#gate-state)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [CampaignManager](../../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java)、[RoundState](../../src/main/java/com/opamb/barotrauma/campaign/RoundState.java) |
| <a id="c-state-resume"></a>`state.resume`<br>**途中重连位置** · 工程 | 返回移动船体<br>战役生命周期 | V4 H3 R2 | ROUND_DUO_FLOOD_20261209、CampaignEvents | F5 / — | 核重启和卸载场景 | 0→2→2 · 开局 | 在途中重连位置场景完成「返回移动船体」，两端核对重启和卸载场景，重进一致<br>**部分完成** · [逐项操作](#gate-state)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。<br>F5 · 移动儒艮、先后开门和关门时重连回工作舱；服务器重启后位置须单核。 | [ROUND_DUO_FLOOD_20261209](../../docs/ROUND_DUO_FLOOD_20261209.md)、[CampaignEvents](../../src/main/java/com/opamb/barotrauma/campaign/CampaignEvents.java) |
| <a id="c-state-survey"></a>`state.survey`<br>**航图探索记录** · 工程 | 保留已知航线<br>战役生命周期 | G1 G2 R1 | CampaignRouteSurvey | F3 / — | 核迷雾和断线重进 | 0→0→0 · 前期 | 在航图探索记录场景完成「保留已知航线」，两端核对迷雾和断线重进，重进一致<br>**部分完成** · [逐项操作](#gate-state)。批0核入口，批0核本型号主用途，批0对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [CampaignRouteSurvey](../../src/main/java/com/opamb/barotrauma/campaign/CampaignRouteSurvey.java) |
| <a id="c-state-checkpoint"></a>`state.checkpoint`<br>**全员失败检查点** · 工程 | 重启专服恢复战役<br>战役生命周期 | R3 R4 V5 | DedicatedCheckpointRestore、CampaignLobby（工作区） | F5 / — | 核损坏档、拒绝权限和恢复失败<br>[排期修订原因](SCHEDULE_CHANGES_20261211.md#c-state-checkpoint) | 1→2→3 · 开局 | 在全员失败检查点场景完成「重启专服恢复战役」，两端核对损坏档、拒绝权限和恢复失败，重进一致<br>**已全部验收** · [逐项操作](#gate-state)。批1核入口，批2核本型号主用途，批3对账收尾。<br>批1 R4 · [已验](../R4_DEDICATED_CHECKPOINT_RECOVERY.md)单人／LAN／专服恢复、缺坏档保全、越权和重复恢复。批3 R5 的宿主断电／强杀另列，不重开已通过分支。 | [DedicatedCheckpointRestore](../../src/main/java/com/opamb/barotrauma/campaign/DedicatedCheckpointRestore.java)、[R4_DEDICATED_CHECKPOINT_RECOVERY](../../docs/R4_DEDICATED_CHECKPOINT_RECOVERY.md) 工作区 |
| <a id="c-state-legacy"></a>`state.legacy`<br>**旧档迁移样本** · 规划缺项 | 安全升级历史档<br>战役生命周期 | R5 B3 | 未见模组实现 | F0 / — | 核未知 ID、嵌套容器、旧合同与备份 | 3→3→3 · 中期 | 在旧档迁移样本场景完成「安全升级历史档」，两端核对未知 ID、嵌套容器、旧合同与备份，重进一致<br>**尚未实现** · [逐项操作](#gate-state)。批3核入口，批3核本型号主用途，批3对账收尾。 各操作均待建。 | [COOP_SYSTEM_CONSTRUCTION](../../docs/COOP_SYSTEM_CONSTRUCTION.md) R5 |
| <a id="c-state-rescue"></a>`state.rescue`<br>**增援穿梭艇** · 规划缺项 | 阵亡者重返主艇<br>战役生命周期 | C8 H6 V5 | 未见模组实现 | F0 / — | 核等待、登艇和断线唯一身份 | 6→6→6 · 后期 | 在增援穿梭艇场景完成「阵亡者重返主艇」，两端核对等待、登艇和断线唯一身份，重进一致<br>**尚未实现** · [逐项操作](#gate-state)。批6核入口，批6核本型号主用途，批6对账收尾。 各操作均待建。 | [COOP_SYSTEM_CONSTRUCTION](../../docs/COOP_SYSTEM_CONSTRUCTION.md) C8 |
| <a id="c-state-settings"></a>`state.settings`<br>**开局规则预设** · 规划缺项 | 选择战役参数<br>战役生命周期 | V6 C1 | 未见模组实现 | F0 / — | 核房主权限及重进一致性 | 6→6→6 · 开局 | 在开局规则预设场景完成「选择战役参数」，两端核对房主权限及重进一致性，重进一致<br>**尚未实现** · [逐项操作](#gate-state)。批6核入口，批6核本型号主用途，批6对账收尾。 各操作均待建。 | [COOP_SYSTEM_CONSTRUCTION](../../docs/COOP_SYSTEM_CONSTRUCTION.md) V6 |
