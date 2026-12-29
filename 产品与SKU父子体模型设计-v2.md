# 跨境电商订单履约系统：产品 / SKU / 父子体模型设计 v2.3

> **版本**：**v2.3（定稿版，替代 v2.2 / v2.1 / v2 / 2026-12-28 的 v1）**
> **定稿日期**：2026-12-29　**基线仓库**：`cbe-pod`（Spring Boot 3.5.16 / MyBatis-Plus 3.5.18.1 / JDK 17，分支 `trae/agent-2cf5d4046164a832`）
> **状态**：✅ **业务主管 v2.2 复审结论「通过」**（前一轮 10 条意见全部落实）；复审另提的 **7 条开发前收口项 N-1~N-7（N-1/N-2 阻断、N-3~N-6 建表前修正、N-7 一期建议定义）已在本版逐条修复并登记于 §0.5**。**D1~D8 决策保持不变，新增 D9（价目键与模式区间解耦，N-6）**。方案已具备进入一期开发的文档条件，待用户下达开工指令。
> **版本说明**：v2.3 相对 v2.2 —— ① 修复费用三入口双扣（N-1：重定义 `allocated_fee` 为收入侧价外附加白名单科目，新增 §6.7.4 互斥矩阵，扩展 R-13）；② 补齐 I-15 抓单契约数据来源（N-2：`ChannelResolveRespDTO` 增 `fulfillmentMode`，缓存值同步）；③ 修正 `customs_mode` 默认值（N-3：`product_sku` 默认 2，组合装服务端显式置 1）；④ 税费口径与守恒式（N-4：新增 `tax_inclusive`，价外税外加／价内税内含分支，I-14 重写）；⑤ 统一金额字段名（N-5：`order_sub_order.payable_amount` → `pay_amount`，与父订单一致）；⑥ 价目键与履约模式区间解耦（N-6：改 `(tenant_id, shop_id, seller_sku, currency, effective_to)`，新增 D9）；⑦ 一期无 L4 时合规状态降级口径（N-7：恒 `2 未上架`，拆分汇总字典）。表数仍为 34（不新增表，仅加列／改键／改默认值）。
> **一轮范围**：只改方案，**不写代码**。
> **评审输入**：技术评审结论「需调整」+ 业务评审结论「需调整」（8 条 P0）+ 业务主管 v2.1 逐条核对意见 + **业务主管 v2.2 复审结论（通过）及 N-1~N-7 开发前收口意见**。

---

## 0. 摘要

### 0.1 本轮结论

v2 在 v1 的四层模型（L1 款式模板 / L2 变体 / L3 交易实例 / L4 渠道标识）之上，补齐了业务侧 8 条 P0 与技术侧 6 条 P0 + 12 条 P1，形成可施工方案：

- **L3 只承载"能定价、能履约、能报关"的身份与成本基准**，售价下沉到 `shop_channel_sku_price`，成本版本化到 `product_sku_cost`。
- **多语言、尺码体系、关务、分市场合规** 各有独立表，不塞 JSON。
- **组合装固化为"无独立库存 + 成分推导"**，并明确拣货展开、定价口径、报关口径、BOM 版本快照四条规则。
- **订单层四层结构**（父订单 → 子订单 → 包裹 → 发货单）+ 8 类拆分原因 + 四套状态机，订单行快照按"可查询字段独立列 + 其余 JSON"划分。
- **多租户、数据权限、区间唯一、逻辑删除语义、事件原子性、金额守恒、履约模式归属** 全部落为可机械校验的"设计不变量"（第 1 节 I-1~I-15）。
- **交付物补齐**：全量 DDL 草案（§8）、字典与菜单清单（附录 B）、接口契约与权限码（§9）、三期划分与验收断言（§10）。

### 0.2 七个决策点速览（D1~D7 已于 2026-12-29 确认，v2.2 保持不变）

| 编号 | 决策点 | 默认结论 | 备选 | 状态 |
|---|---|---|---|---|
| D1 | 产品库是否按租户隔离 | **按租户隔离**（`TenantBaseDO` + `tenant_id`，UK 含 `tenant_id`） | 平台级共享 + `@TenantIgnore` | ✅ 已确认（用户，2026-12-29） |
| D2 | 店铺是否等于租户 | **租户 ⊃ 多店铺**（`tenant_id` 与 `shop_id` 两层） | 一租户一店铺 | ✅ 已确认（用户，2026-12-29） |
| D3 | 换货源/采购类型是否新建 L3 | **不新建**，改字段 + 货源版本表；仅"库存不可互换"才新建 L3 | 一律新建 L3 | ✅ 已确认（用户，2026-12-29） |
| D4 | 成本是否本期自建 | **本期自建** `product_sku_cost`（版本化，含头程/关税/包材） | 只存 `standard_cost` 单值 | ✅ 已确认（用户，2026-12-29） |
| D5 | shop / order 是否本期范围 | **三期制**：一期 product、二期 shop、三期 order；本期只交付设计 | shop 与 product 同期 | ✅ 已确认（用户，2026-12-29） |
| D6 | ADR 是否入库 | **入库**（`docs/adr/`），本文第 1 节不变量先行作为替代判据 | 不入库，以本文为判据 | ✅ 已确认（用户，2026-12-29） |
| D7 | 表前缀 | **`product_` / `shop_` / `order_`**（与模块名、路由、服务名一致） | `pdm_` / `som_` / `ord_` | ✅ 已确认（用户，2026-12-29） |

> v2.2 新增 **D8 履约模式承载层**（L3 仅默认值、实际以 `shop_channel_sku` 承载），由架构师定稿、供用户知会，详见 §11 D8。
>
> v2.3 新增 **D9 价目键与履约模式区间解耦**（N-6：价目改以 `(shop_id, seller_sku, currency)` 为业务键，切模式不复制价目），属建表前修正的架构裁决，详见 §11 D9。D1~D8 编号与结论均不变。

### 0.3 v1 → v2 变更映射（覆盖核对表）

| 来源 | 条目 | v2 落点 |
|---|---|---|
| 业务 P0-1 | 价格与币种（L3 只留成本基准 + 渠道价目 + 快照含 fx/settle/landed_cost） | §4.4 成本、§5.4 渠道价目、§6.4 快照 |
| 业务 P0-2 | 多语言（sku_i18n、属性值 i18n、尺码映射、order_lang） | §3.5、§4.2、§6.4 |
| 业务 P0-3 | 关务（原产国/申报价币种/材质用途/法定计量单位/电池危品） | §4.6 |
| 业务 P0-4 | 合规改为分市场表 | §4.7 |
| 业务 P0-5 | 履约模式 FBA/FBM/3PL/POD/预售 + `sku_type` | §4.1、§4.9 |
| 业务 P0-6 | 组合装（独立库存二选一、展开拣货、定价报关口径、BOM 版本） | §4.8 |
| 业务 P0-7 | 履约拆分（8 类拆因 + 四层结构 + 状态机） | §6.2、§6.3、§6.5 |
| 业务 P0-8 | 订单快照补齐（汇率/税费/语言/履约模式/成分） | §6.4 |
| 技术 P0-1 | 多租户缺失 | §7.1、I-7/I-8 |
| 技术 P0-2 | 数据权限缺失 | §7.2 |
| 技术 P0-3 | `som_channel_sku` UK 引用不存在列 | §5.3 |
| 技术 P0-4 | `attr_hash` 未定义 | §3.3 |
| 技术 P0-5 | 无 DDL / 字典 / 菜单权限 | §8、§10.4、附录 B |
| 技术 P0-6 | ADR 不在仓库，验收不可执行 | §1、§10.3、§11 D6 |
| 技术 P1-1 | 有效区间无唯一约束 | §1 I-5、§8.1 |
| 技术 P1-2 | 逻辑删除 × `effective_to` 语义冲突 | §7.3、I-6 |
| 技术 P1-3 | 价格模型缺失 | §5.4 |
| 技术 P1-4 | 成本只有 `cost_ref` | §4.4 |
| 技术 P1-5 | `dim_mm` 字符串 | §4.1 |
| 技术 P1-6 | 8 个悬空引用 | §3.7、附录 A |
| 技术 P1-7 | L2→L3 判据自相矛盾 | §4.1.2、§11 D3 |
| 技术 P1-8 | 事件无原子性 | §9.5 |
| 技术 P1-9 | 批量契约无边界 | §9.2 |
| 技术 P1-10 | BOM 约束缺失 | §4.8 |
| 技术 P1-11 | EAV 无法高效筛选 | §3.4 |
| 技术 P1-12 | 枚举/状态机缺失 | §6.5、附录 B |

### 0.4 v2.2 业务复核整改记录

**一、8 条 P0 逐条状态（v2.1 复核：3 完整／5 部分 → v2.2 全部补齐）**

| 条目 | v2.1 复核 | 缺口 | v2.2 整改落点 | v2.2 状态 |
|---|---|---|---|---|
| P0-1 价格与币种 | ✅ 完整 | — | 保持 §4.4、§5.4、§6.4；另在 §6.7 补费用与利润口径 | ✅ 完整 |
| P0-2 多语言 | ✅ 完整 | — | 保持 §3.5、§4.2；另在 §7.3 修正 i18n UK 与逻辑删除冲突 | ✅ 完整 |
| P0-3 关务 | ⚠️ 部分 | `customs_mode` 无列；`market`↔`dest_country` 无映射 | §4.1/§4.8 落 `customs_mode`；§3.6 新增 `product_market_country` | ✅ 完整 |
| P0-4 合规分市场 | ✅ 完整 | `compliance_status` 汇总口径未定 | §4.7 明确「按在售市场判定」 | ✅ 完整 |
| P0-5 履约模式 | ⚠️ 部分 | L3 单值无法表达「US 走 FBA、JP 走 FBM」，且 I-12 禁止新建 L3 | §4.9 **定死**：L3 仅默认值，实际以 `shop_channel_sku.fulfillment_mode` 承载 | ✅ 完整 |
| P0-6 组合装 | ⚠️ 部分 | `customs_mode` 悬空；嵌套规则两处表述矛盾 | §4.8 落列 + 统一为「BOM 深度 ≤ 3」单一口径 | ✅ 完整 |
| P0-7 履约拆分 | ⚠️ 部分 | 行级折扣/运费/优惠券分摊空白，子订单无金额 | §6.6 分摊算法；§6.3 补 `discount_amount`/`shipping_amount`/`allocated_fee`；子订单补金额汇总；新增 `order_order_fee` | ✅ 完整 |
| P0-8 订单快照 | ⚠️ 部分 | `snapshot_json` 缺 `customParams`（v1 有、v2.1 回归） | §4.10 定制参数链路；§6.4 补 `customParams{designFileId,text,position,printMethod,previewUrl}` | ✅ 完整 |

**二、阻断项与需修正项（M-1~M-5，开发前必须完成；M-1/M-2 为业务方标注的阻断项）**

| 编号 | 复核意见 | v2.2 处置 |
|---|---|---|
| M-1 | POD 定制参数链路缺失（`order_order_item` 无定制列、快照无 `customParams`） | §4.10 定义定制参数模型与「属订单行、不进变体维度」规则；§6.4 快照补 `customParams`；§6.3 订单行补 `custom_snapshot` 说明 |
| M-2 | 拆单金额分摊规则空白 | §6.6 给出分摊算法（按行金额占比 + 尾差归最大行 + 部分退款冲减顺序）；§6.3/§8.4 补字段 |
| M-3 | `customs_mode` 规则悬空（文中提及、两表均无列） | `product_sku.customs_mode` + `product_sku_bundle.customs_mode` 落列，§4.8/§8 同步 |
| M-4 | 履约模式单值死结 | §4.9 定死「L3 = 默认值 + L4 承载」，`shop_channel_sku` 增 `fulfillment_mode`；`product_sku_fulfillment` 降级为三期可选扩展（决策 D8） |
| M-5 | 利润口径不闭合（landed_cost 不含仓储费；无佣金/FBA 配送费/支付手续费） | §6.7 定义费用表 `order_order_fee` + 父订单汇总列 + 利润公式；`cost_type` 增「7 仓储」，并明确**仓储费归期间费用、默认不入 `landed_cost`**（可配置纳入） |

**三、建议项（不阻断，已一并修正）**

| 编号 | 复核意见 | v2.2 处置 |
|---|---|---|
| S-1 | i18n / 关务 / 属性表逻辑删除与 UK 冲突 | §7.3 新增**第三族「覆盖族」**：`product_sku_i18n`、`product_sku_customs`、`product_variant_attr`、`product_size_mapping`、`product_attr_value_i18n` 改为**覆盖更新（upsert）+ 不提供 delete**；`product_attr_value` 改 `status` 停用 |
| S-2 | `market` 与 `dest_country` 补映射 | 新增 `product_market_country`（`[平台级]`，`market_code` → `country_code` 一对多），§3.6 + §8.2 DDL |
| S-3 | `compliance_status` 汇总改为按在售市场判断 | §4.7 改为「取该 SKU 有效 L4 映射对应的 marketplace 集合，逐个校验；不在售市场不计入」 |
| S-4 | 组合装嵌套规则表述合并统一 | §4.8 统一为单条：**BOM 展开深度 ≤ 3（含自身），禁止自引用与环，组合装→组合装最多再嵌 1 层** |
| S-5 | 退货回流属已知缺口 | §6.8 明确标注「退货入库/质检/再上架/退款冲减」为**已知缺口**，排入四期；风险登记 R-11 |

### 0.5 v2.3 开发前收口整改记录（业务主管 v2.2 复审：结论通过，另提 N-1~N-7）

> 业务主管对 v2.2 的复审结论为**通过**（前一轮 10 条意见全部落实）；以下 7 条为复核中发现的开发前收口项，其中 **N-1/N-2 为阻断项**，**N-3~N-6 为建表前必须修正项**，**N-7 一期可后置但本版先行定义口径**。v2.3 逐条修复如下，D1~D8 已确认决策不变。

| 编号 | 级别 | 收口意见（问题） | v2.3 修复落点 | 状态 |
|---|---|---|---|---|
| **N-1** | 🔴 阻断 | **费用双扣**：§6.6.2 把支付手续费/包装费放进行级 `allocated_fee`，利润公式又同时扣 `allocated_fee` 与 `order_order_fee(fee_type=3)`；包材在 `cost_type=4` 与包装费里重复 | ① §6.6.2 重定义 `allocated_fee` 为**收入侧价外附加白名单科目**（仅放既不进落地成本、也不进 `order_order_fee` 的项目，如买家承担的礼品包装/加急/定制加价），删除「支付手续费、包装费」示例；② 新增 **§6.7.4 三入口互斥矩阵**（落地成本／费用表／行附加费各有白名单与唯一入口）；③ §6.7.3 利润公式删除「− 行分摊费用 allocated_fee」成本扣减，`allocated_fee` 只作收入加项；④ **R-13 扩展**为费用三入口重复归集风险；⑤ §10.3 增互斥断言 | ✅ 已修复 |
| **N-2** | 🔴 阻断 | **I-15 契约断裂**：`order_order_item.fulfillment_mode NOT NULL`，但 `ChannelResolveRespDTO` 不返回 `fulfillmentMode`，`SkuSnapshotRespDTO` 仅 L3 默认值，订单行拿不到 L4 实际值，集成断言无数据来源 | ① §9.2.2 `ChannelResolveRespDTO` 增 **`fulfillmentMode`**（L4 区间行实际值，必填）；② §9.4 缓存值由 `{productId, effectiveFrom}` 扩为 `{productId, channelSkuId, fulfillmentMode, effectiveFrom}`，模式切换事件 `SHOP_CHANNEL_SKU_CHANGED` 驱动失效；③ §5.6 解析链路明确行值取①、L3 快照值仅兜底；④ 兜底语义定死（L4 值缺失才用 L3 默认并记 `fulfillmentSource=L3_DEFAULT` + 告警；未命中映射仍进异常池，不猜）；⑤ §10.3 I-15 断言改为校验 DTO→订单行 | ✅ 已修复 |
| **N-3** | 🟠 建表前 | **`customs_mode` 默认值写反**：`product_sku.customs_mode` DDL 默认 1，但规则是非组合装固定 2 | ① §8.2 DDL 默认值 **1 → 2** 并改注释；② §4.1/§4.8 明确：非组合装（`sku_type≠3`）服务端强制 2；组合装（`sku_type=3`）建单时**显式置 1**（按成分申报），显式选 2 时整体申报；③ `product_sku_bundle.customs_mode` 保留默认 1（成分行级覆盖，语义不同）；④ 附录 B 字典取值说明同步；⑤ §10.3 断言扩为「DDL 默认 2 + 非组合装写 1 被纠正为 2 + 组合装显式置 1」 | ✅ 已修复 |
| **N-4** | 🟠 建表前 | **金额守恒未含税费**：I-14 守恒式无 `tax_amount`，价外税（US/CA）与价内税（EU/JP）口径冲突；未明确 `pay_amount` 税前还是税后 | ① 定死 **`order_order.pay_amount` = 买家含税实付总额**；② `order_order`/`order_order_item` 新增 **`tax_inclusive`** 快照标志（0 价外税／1 价内税，源自价目与店铺配置）；③ **I-14 重写为分支守恒**：价外税 `pay = goods − discount + shipping + allocated_fee + tax_amount`；价内税 `tax_amount` 已含于 `goods_amount` 仅作税额拆分（memo），不另加；④ §6.6.2 增税费分摊行、§6.6.3 子订单公式与 §6.7.3 利润口径（价内税从含税收入拆出）同步；⑤ 新增 **R-15** 税口径配置风险 | ✅ 已修复 |
| **N-5** | 🟠 建表前 | **`payable_amount` 字段不存在**：`order_order` 只有 `pay_amount`，守恒式与验收断言却引用 `payable_amount` | 全文字段名统一为 **`pay_amount`**：`order_sub_order.payable_amount` DDL 列改名为 `pay_amount`（§8.4），§6.3 表结构、§6.6.3/§6.6.4 公式、I-14、§10.3 断言中的 `payable_amount` 全部替换；语义统一为「应付＝买家实付」，本期不另设 `paid_amount`（未支付状态由 `status=0` 表达） | ✅ 已修复 |
| **N-6** | 🟠 建表前 | **切履约模式切断价目**：切模式按区间族新增 `shop_channel_sku` 行（新 id），`shop_channel_sku_price` 以 `channel_sku_id` 为键会断链 | 采用**改键方案**（备选「同事务复制价目到新 id」否决，理由见 D9）：① 价目业务键改为 **`(tenant_id, shop_id, seller_sku, currency, effective_to)`**，价目表删 `channel_sku_id` 列、增 `seller_sku` 冗余列；② 价目与履约模式为**两条独立时间轴**，抓单按 `(shop_id, seller_sku, currency, occurredAt)` 独立匹配价目区间；③ 切模式**无需复制价目**（§4.9.4、§5.4）；④ `ChannelPriceReqDTO` 与 §9.4 价目缓存 key 同步；⑤ 新增 **D9** 决策记录与 §10.3 断链回归断言 | ✅ 已修复 |
| **N-7** | 🟡 一期可后置（本版定义） | 一期无 L4 时 `compliance_status` 恒为「未上架」，缺降级口径 | §4.7 新增**一期降级口径**：一期 shop 域未建、在售市场集合为空，重算任务将 `compliance_status` 恒置 **`2 未上架`**，不做合规判定、不阻断主数据；DDL 默认值改 2；二期 L4 上线后事件驱动自动切换为按在售市场判定，状态可重算覆盖、**无需数据迁移**；同时拆分两个字典：资质行 `product_compliance_status`（0~4）与 SKU 汇总 `product_sku_compliance_status`（0 合规/1 不合规/2 未上架），字典总数 20 → 21 | ✅ 已修复（口径先行，二期生效） |

---

## 1. 设计不变量（Invariants）

本节是全文的判据来源，也是验收的机械检查项。任何实现与本节冲突即为缺陷，不以"业务灵活"为由绕过。

| 编号 | 不变量 | 校验方式 |
|---|---|---|
| **I-1** | L1 款式模板与 L4 渠道父体都不是履约单位；订单行、库存、报关、成本只引用 L3 `product_sku.id` | 代码评审 + 单测断言 `order_order_item.product_id` 非空且外键指向 `product_sku` |
| **I-2** | `product_sku` 表与 `product-api` 契约中不出现任何平台标识（`seller_sku` / `parent_asin` / `child_asin` / `fnsku` / `msku`） | `grep -riE "asin\|seller_sku\|fnsku\|msku" cbe-module-product-api/src cbe-module-product-server/src/main/java/**/dataobject` 为空 |
| **I-3** | 平台标识只在 `shop` 域；引用方向固定为 L4 → L3 单向，禁止回灌 | DDL 检查：`shop_*` 表含平台标识，`product_*` 表不含 |
| **I-4** | 快照只允许出现在订单行与履约单据；主数据表不得冗余上级字段 | `product_sku` 不含 template/variant 业务字段（允许存 `variant_id`） |
| **I-5** | 所有"区间表"用 `effective_to` 哨兵值 `9999-12-31 23:59:59.000`（非 NULL）+ `UNIQUE (owner..., effective_to)` 保证"至多一条未失效记录" | DDL 检查区间表 UK 结构；集成测试并发改绑不产生两条未失效行 |
| **I-6** | 表分三族：**主数据族**（逻辑删除，UK 不含 `deleted`，编码永久占用）、**区间/流水族**（只增不改，失效靠 `effective_to`/`status`，不提供 delete）、**覆盖族**（`(owner, key)` 唯一的配置型子表，覆盖更新/upsert，不提供 delete，`deleted` 恒 0） | 接口清单无对应 `delete`；DDL 检查 UK 结构；§7.3 族归属表 |
| **I-7** | 租户表必须继承 `TenantBaseDO` 且 DDL 含 `tenant_id`；平台级共享表必须加 `@TenantIgnore` 并在 DDL 注释标注 `[平台级]` | 反射单测：所有 `*DO` 必为 `TenantBaseDO` 子类或带 `@TenantIgnore` |
| **I-8** | 唯一键一律以 `tenant_id` 打头（平台级共享表除外） | DDL 检查 |
| **I-9** | 价格不落 L3：L3 只有成本基准（`standard_cost` / `cost_currency`）；售价在 `shop_channel_sku_price` | `product_sku` 无 `price`/`sale_price` 字段 |
| **I-10** | 组合装（`sku_type=3`）一律 `stock_mode=2`（成分推导），**不持有独立库存**；订单行展开成分拣货；BOM 版本写入订单快照；**BOM 展开深度 ≤ 3 且禁止环** | 单测：组合装不允许 `stock_mode=1`；快照含 `bomVersion`；深度 4 的 BOM 保存报错 |
| **I-11** | 事件必须经 `product_event_outbox` 与业务同事务落库后投递，带 `eventId` / `version` / `changedFields`；消费端按 `eventId` 幂等 | 单测：事务回滚时无消息投递；重复投递消费一次 |
| **I-12** | `template_code` / `variant_code` / `sku_code` 永不复用；`product_sku.id` 不因改价、改图、换货源、**换履约模式**、换刊登渠道而变更 | 代码评审 + 集成测试：改货源/切 FBA→FBM 后 `product_sku.id` 不变 |
| **I-13** | **定制参数（POD）只存在于订单行**：不落 `product_sku`、不进 `product_variant_attr`、不作为变体维度；订单行必须落 `customParams` 快照 | 反射单测：`product_sku` 无 `custom*` 字段；快照 Schema 校验 `customParams` 存在性 |
| **I-14** | **金额守恒（v2.3 含税费分支，字段统一 `pay_amount`，修 N-4/N-5）**：`order_order.pay_amount` 为**买家含税实付总额**（落列）；`order_sub_order.pay_amount` 为子订单汇总落列；订单行**不设 `pay_amount` 列**，行应付为计算值 `itemPay`。逐行恒等式按 `tax_inclusive` 分支——价外税（`=0`，US/CA）：`itemPay = goods_amount − discount_amount + shipping_amount + allocated_fee + tax_amount`；价内税（`=1`，EU/JP）：`tax_amount` 已含于 `goods_amount`（税额拆分 memo），`itemPay = goods_amount − discount_amount + shipping_amount + allocated_fee`，**不得再 +tax_amount**。父订单 `pay_amount = Σ itemPay = Σ sub_order.pay_amount`；`refunded_amount <= pay_amount`；分摊容差 0.01 且尾差归最大行（并列归最小 item id），部分退款后仍守恒 | 单测：价外/价内两套守恒断言 + 子订单求和断言 + 尾差归属断言 + DDL/DO/VO 代码 grep 无 `payable_amount` 残留（设计文档中的改名说明性引用除外） |
| **I-15** | **履约模式以渠道为准（v2.3 补齐数据来源，修 N-2）**：`product_sku.fulfillment_mode` 仅为默认值；同一 SKU 在不同店铺/市场可不同模式，订单行实际取值来自抓单解析契约 `ChannelResolveRespDTO.fulfillmentMode`（即 `shop_channel_sku.fulfillment_mode` 成交时刻区间值），`SkuSnapshotRespDTO.fulfillmentMode` 仅作 L3 兜底、不得覆盖 L4 值 | 集成测试：`resolveBatch` 响应含 `fulfillmentMode` 且订单行落库值与之一致；同一 SKU 在美国店 FBA、日本店 FBM，履约链路各取各值且 L3 不变；缓存值含该字段 |

**派生规则**：新增任何表前，先回答三个问题——(a) 租户内还是平台级？(b) 是"主数据"还是"区间/流水"？(c) 是否需要参与数据权限？答案决定基类、UK 形态与是否提供 delete 接口。

---

## 2. 分层模型总览

### 2.1 四层 + 三层支撑

```
L1 product_template ──┬─ 款式模板（内部父体）：不可售、无库存、无价格
                      └─ 定义可变体维度（product_template_attr_def）
        │ 1:N
L2 product_variant ─── 变体（内部子体）：规格组合，仍不可售
        │ 1:N（判据见 §4.1.2）
L3 product_sku ─────── 交易实例：唯一可定价/可履约/可报关单位（分：备货 / 按单生产 / 组合装）
        │ 1:N
L4 shop_channel_listing (平台父体) ── shop_channel_sku (MSKU ↔ productId) ── shop_channel_sku_price

支撑层（横切）
  S1 属性与多语言：product_attr_value(+i18n)、product_size_group / product_size_mapping、product_sku_i18n
  S2 成本与关务合规：product_sku_cost、product_sku_source、product_sku_customs、product_sku_compliance
  S3 订单履约：order_order → order_sub_order → order_package → order_shipment（+ order_after_sale / order_parse_exception）
```

### 2.2 表族清单

| 表 | 域 | 租户 | 数据权限 | 写入方 | 变更频率 | 关键事件 |
|---|---|---|---|---|---|---|
| `product_category` | product | 租户内 | 否 | 产品维护 | 低 | — |
| `product_brand` | product | 租户内 | 否 | 产品维护 | 低 | — |
| `product_template` | L1 | 租户内 | 是（dept/owner） | 产品/设计 | 低 | `PRODUCT_TEMPLATE_CHANGED` |
| `product_template_attr_def` | L1 | 租户内 | 否 | 产品/设计 | 低 | 同上 |
| `product_variant` | L2 | 租户内 | 是 | 产品开发 | 中 | `PRODUCT_VARIANT_CHANGED` |
| `product_variant_attr` | L2 | 租户内 | 否 | 产品开发 | 中 | 同上 |
| `product_attr_value` / `_i18n` | S1 | 租户内 | 否 | 产品维护 | 低 | — |
| `product_size_group` / `_mapping` | S1 | 租户内 | 否 | 产品维护 | 低 | — |
| `product_market_country` | S1 | **平台级**（`@TenantIgnore`） | 否 | 系统/关务 | 低 | — |
| `product_sku` | L3 | 租户内 | 是 | 运营 | 高 | `PRODUCT_SKU_CHANGED` |
| `product_sku_i18n` | S1 | 租户内 | 否 | 运营/翻译 | 高 | `PRODUCT_SKU_I18N_CHANGED` |
| `product_sku_image` | S1 | 租户内 | 否 | 运营/设计 | 高 | `PRODUCT_SKU_CHANGED` |
| `product_sku_cost` | S2 | 租户内 | 是（财务可见性） | 财务/采购 | 高 | `PRODUCT_COST_CHANGED` |
| `product_sku_source` | S2 | 租户内 | 是 | 采购 | 中 | `PRODUCT_SOURCE_CHANGED` |
| `product_sku_customs` | S2 | 租户内 | 否 | 关务 | 中 | `PRODUCT_CUSTOMS_CHANGED` |
| `product_sku_compliance` | S2 | 租户内 | 否 | 合规 | 中 | `PRODUCT_COMPLIANCE_CHANGED` |
| `product_sku_bundle` | L3 | 租户内 | 否 | 运营 | 中 | `PRODUCT_BOM_CHANGED` |
| `product_event_outbox` | 支撑 | 租户内 | 否 | 系统 | 高 | — |
| `shop_info` | L4 | 租户内 | 是（按店铺） | 店铺管理 | 低 | `SHOP_CHANGED` |
| `shop_channel_listing` | L4 | 租户内 | 是 | 渠道适配 | 高 | `SHOP_LISTING_CHANGED` |
| `shop_channel_sku` | L4 | 租户内 | 是 | 渠道适配 | 高 | `SHOP_CHANNEL_SKU_CHANGED` |
| `shop_channel_sku_price` | L4 | 租户内 | 是 | 运营/定价 | 高 | `SHOP_PRICE_CHANGED` |
| `shop_fx_rate` | L4 | 租户内 | 否 | 财务 | 日 | — |
| `order_order` | L3' | 租户内 | 是 | 抓单 | 高 | `ORDER_CREATED` |
| `order_order_item` | L3' | 租户内 | 是 | 抓单 | 高 | — |
| `order_sub_order` | L3' | 租户内 | 是 | 拆单引擎 | 高 | `ORDER_SPLIT` |
| `order_package` | L3' | 租户内 | 是 | 履约 | 高 | `PACKAGE_CREATED` |
| `order_shipment` / `_item` | L3' | 租户内 | 是 | 履约 | 高 | `ORDER_SHIPPED` |
| `order_after_sale` | L3' | 租户内 | 是 | 售后 | 中 | `AFTER_SALE_CREATED` |
| `order_parse_exception` | L3' | 租户内 | 否 | 抓单 | 高 | — |
| `order_order_fee` | L3' | 租户内 | 是 | 财务/对账 | 高 | `ORDER_FEE_CHANGED` |

> 说明：`order_*` 属三期范围（D5 已确认：三期制），一期不建表。

### 2.3 关键演进自由度（v1 三条 + v2 新增两条）

| 自由度 | 保障机制 |
|---|---|
| 加变体不动模板 | 变体维度存 `product_variant_attr`，模板只存维度定义 |
| 改价不动变体 | 售价在 `shop_channel_sku_price`，成本在 `product_sku_cost` |
| 换平台不动实例 | L4 多行映射 + 有效区间，L3 零改动 |
| **换货源不动实例**（v2 新增，D3） | 货源存 `product_sku_source`（主/备 + 区间），`product_sku.id` 不变 |
| **加市场不动模型**（v2 新增） | 关务按 `dest_country` 覆盖、合规按 `market` 分行、价目按 `currency` 分行 |
---

## 3. L1 / L2 产品定义层

### 3.1 L1 款式模板 `product_template`

承载"一类产品是什么"，对应旧 `product_matrix`。**不放**：价格、库存、重量、图片、店铺、平台 ID、刊登状态。

关键字段：`template_code`（UK，永不复用）、`template_name`、`main_sku`（展示用，非可售单位）、`category_id`、`brand_id`、`declare_name`、`hs_code`（默认值，SKU 可覆盖）、`sds_code`、`lifecycle_status`、`owner_user_id`、`dept_id`、`version`。

规则：

- 父体（本表）不参与库存、定价、报关、履约计算（I-1）。
- `declare_name` / `hs_code` 只是"默认继承值"，实际申报以 `product_sku_customs` 为准；继承关系在 Service 层解析，不物理复制到 SKU 表（避免双写不一致）。

### 3.2 可变体维度定义 `product_template_attr_def`

| 字段 | 说明 |
|---|---|
| `attr_key` | 如 `color` / `size` / `craft` |
| `attr_name` | 展示名（多语言走 `product_attr_value_i18n` 或字典） |
| `attr_type` | 1 枚举 / 2 文本 / 3 数值 / 4 日期 |
| `is_variant` | 1 参与变体维度 / 2 仅描述（如"型号名"，Amazon 非变体属性） |
| `is_size` | 1 表示尺码维度，关联 `size_group_id` 做体系映射 |
| `required` / `sort` | 必填与排序 |

`UNIQUE (tenant_id, template_id, attr_key)`。

### 3.3 L2 变体 `product_variant`

承载"款式下的具体规格组合"，对应旧 `product_matrix_child`。**不放**：可售价格、库存、重量、图片、货源、采购类型。

关键字段：`template_id`（只下行 id）、`variant_code`（UK，永不复用）、`attrs_hash`、`lifecycle_status`、`version`。

**`attrs_hash` 定义（修正 v1 的未定义字段）**：写入时把该变体全部 `product_variant_attr` 按 `attr_key` 升序、同 key 内按 `attr_value` 升序拼成 `key1=value1|key2=value2`，做 SHA-256 十六进制小写，存 `CHAR(64)`。约束 `UNIQUE (tenant_id, template_id, attrs_hash)` 用于防重复组合；维护方为 `VariantService.saveAttrs()`，属性变更必须同事务重算（不允许旁路更新 `product_variant_attr`）。

`cost_ref` / `package_ref` / `capacity_ref` **删除**（悬空引用），成本改由 `product_sku_cost` 承载，包材成本作为 `cost_type=4` 的一种。

### 3.4 变体属性 `product_variant_attr`（EAV，但可筛选）

| 字段 | 说明 |
|---|---|
| `variant_id` / `attr_key` / `attr_value` | `attr_value` 为**内部规范值**（枚举型对应 `product_attr_value.canonical_value`） |
| `value_num` | 数值型冗余（`DECIMAL(18,4)`），供区间筛选（修 v1 P1-11：字符串比较会把 "9cm" > "10cm" 判错） |
| `value_date` | 日期型冗余 |

索引：`UNIQUE (variant_id, attr_key)`、`KEY (tenant_id, attr_key, attr_value)`、`KEY (tenant_id, attr_key, value_num)`。

配套 `product_attr_value`（属性可选值字典：`attr_key` + `value_code` + `canonical_value` + `sort`）与 `product_attr_value_i18n`（`attr_value_id` + `lang` + `display_value`），满足业务 P0-2 的"属性值 i18n"。

### 3.5 尺码体系映射

业务 P0-2 要求"尺码体系映射"。设计为"尺码组 + 体系映射"，与 EAV 解耦：

- `product_size_group`：一个尺码组（如某款 T 恤的 S/M/L/XL 集合），`UNIQUE (tenant_id, code)`。
- `product_size_mapping`：组内各体系标签，`(size_group_id, size_system, size_label, canonical_value, sort)`，`UNIQUE (size_group_id, size_system, size_label)`。

规则：变体维度 `attr_key='size'` 时，`attr_value` 存 `canonical_value`（内部规范值，如 `M`）；对某市场展示时按 `(size_group_id, size_system)` 反查 `size_label`（如 US=M、JP=L、EU=38）。**禁止**把体系标签写进 `attr_value`，否则同一实物在不同市场无法归并。

### 3.6 分类与品牌（消除悬空引用）

- `product_category`：`parent_id` + `path` + `level` + `sort` + `status`，`UNIQUE (tenant_id, code)`，`KEY (tenant_id, parent_id)`。
- `product_brand`：`code` + `name` + `country_code`，`UNIQUE (tenant_id, code)`。

选型理由：Amazon 非变体属性（品牌、商品类型）要求全族一致，品牌必须是受控字典而非自由文本。

**`market` ↔ `dest_country` 映射**（v2.2 新增，修 S-2）：合规按 `market` 组织、关务按 `dest_country` 组织，两者需可换算，否则"欧盟合规已生效但发往 DE 缺申报要素"这类问题无法自动发现。

- `product_market_country`（`[平台级]`，`@TenantIgnore`）：`(market_code, country_code, is_default, sort)`，`UNIQUE (market_code, country_code)`，`KEY (country_code)`。
- 语义：`market_code` 为业务市场（`EU` / `US` / `JP` / `UK` / `AU` …），`country_code` 为 ISO-3166-1 alpha-2，一个市场对应多个国家（EU → 27 国）。
- 使用：关务取数时 `market → countries` 展开，逐个国家按 `product_sku_customs` 的「精确国家 → `'*'` 默认」回退取数；任一国家缺关务要素则该市场不可售。合规校验同理反向聚合。

### 3.7 v1 悬空引用处置表（技术 P1-6）

| v1 字段 | v2 处置 |
|---|---|
| `category_id` | 自建 `product_category` |
| `brand_id` | 自建 `product_brand` |
| `hs_code_ref` | 改为字符串 `hs_code`（模板默认 + SKU 覆盖）；HS 字典表二期可选 |
| `sds_code` | 保留字符串，不建引用 |
| `cost_ref` | 自建 `product_sku_cost`（版本化） |
| `package_ref` | **删除**；包材成本入 `product_sku_cost.cost_type=4` |
| `capacity_ref` | **删除**；产能属 production 域，后续以外置 API 接入，不在 L2 留空引用 |
| `image_ref` | 自建 `product_sku_image`（`url` + `infra_file.file_id`） |
| `source_ref` | 自建 `product_sku_source`（`supplier_code` 外置字符串 + 主/备 + 区间） |

---

## 4. L3 交易实例层（唯一履约单位）

### 4.1 `product_sku` 主表

#### 4.1.1 身份与字段划分

| 字段 | 说明 |
|---|---|
| `id` | productId，下游唯一认可的产品标识；**永不因改价/改图/换货源/换履约模式而变更** |
| `variant_id` | 可空（组合装不挂变体） |
| `sku_code` | 内部 SKU，`UNIQUE (tenant_id, sku_code)`，永不复用 |
| `sku_type` | 1 备货型 / 2 按单生产（POD）/ 3 组合装 |
| `fulfillment_mode` | **默认值**：1 FBA / 2 FBM / 3 3PL / 4 POD / 5 预售（字典 `product_fulfillment_mode`）；实际履约模式以 `shop_channel_sku.fulfillment_mode` 为准（I-15、§4.9） |
| `stock_mode` | 1 实物库存 / 2 成分推导（`sku_type=3` 固定为 2，I-10） |
| `customs_mode` | 1 按成分分别申报（拆包）/ 2 整体申报；**DDL 默认 2（v2.3 修正，N-3）**：非组合装（`sku_type≠3`）服务端强制 2；组合装（`sku_type=3`）建单时由 Service **显式置 1**（按成分申报），仅当业务选择整体申报时显式传 2（§4.8） |
| `purchase_type` | 采购类型（字典） |
| `weight_g` / `length_mm` / `width_mm` / `height_mm` | **独立数值列**（修 v1 `dim_mm VARCHAR`），`volume_mm3` 为生成列，供体积重计费 |
| `standard_cost` / `cost_currency` | 成本基准（快查用），明细见 `product_sku_cost`（D4） |
| `drafting_status` / `compliance_status` / `lifecycle_status` | 制图、合规汇总、内部生命周期状态（非刊登状态） |
| `presale_days` | `fulfillment_mode=5` 必填 |
| `owner_user_id` / `dept_id` | 数据权限锚点（§7.2） |
| `version` | `@Version` 乐观锁，已由 `OptimisticLockerInnerInterceptor` 支持 |

**明确不进 L3**：平台标识（I-2）、售价（I-9）、上级款式字段（I-4）、库存数量（归 WMS/库存域）。

#### 4.1.2 L2 → L3 判据（统一 v1 的自相矛盾，D3）

**唯一锚点：库存是否可互换。**

| 变更 | 处置 | 理由 |
|---|---|---|
| 换货源、换供应商、换采购价 | **改字段 + 新增 `product_sku_source` 区间**，不新建 L3 | 同一实物，库存连续，历史订单不迁移 |
| 换采购类型（备货/代发） | 改 `purchase_type` | 同上 |
| 换制图 / 换主图 / 改文案 | 改 `product_sku_image` / `product_sku_i18n` | 同上 |
| 改价 | 写 `shop_channel_sku_price` 新区间 | 同上 |
| **包装规格/装箱数不同** | **新建 L3** | 拣货、计费、报关单位不可互换 |
| **定制策略不同（POD 参数 vs 现货）** | **新建 L3**（`sku_type` 不同） | 履约路径不同，库存不可互换 |
| **成本结构差异到需独立核算且不可互换** | 新建 L3 | 利润口径不同 |
| 多店铺/多平台/多 MSKU 刊登 | **不新建**，走 L4 多行 | 同一实物 |

判据表述（写进 `SkuService` 注释与评审清单）：

> 两个候选 SKU 若可共用同一份库存而不产生履约错误，则是同一个 L3；否则是两个 L3。

因此 v1 的"L2→L3 一对多因为不同货源/采购类型"一句**作废**，改为"因为包装规格与定制策略"。

### 4.2 多语言 `product_sku_i18n`（业务 P0-2）

`(sku_id, lang, sku_name, sub_title, description, keywords)`，`UNIQUE (sku_id, lang)`；`lang` 用 BCP-47（`en-US` / `ja-JP` / `de-DE`）。

规则：`product_sku.sku_name` 只存内部/中文名，任何面向买家的展示名一律来自 i18n 表，缺失时按店铺默认语言回退，**不允许多语言拼在同一字段**。

### 4.3 图片 `product_sku_image`

`(sku_id, url, file_id, image_type, sort)`；`file_id` 对应 `infra_file.id`（复用 infra 文件服务，不自建素材域）。

### 4.4 成本与落地成本 `product_sku_cost`（业务 P0-1 / 技术 P1-4，D4）

成本是**时点数据**，订单利润必须按成交时成本计算，因此必须是"版本 + 有效区间"表：

| 字段 | 说明 |
|---|---|
| `sku_id` / `cost_type` | `cost_type`：1 采购 / 2 头程 / 3 关税 / 4 包材 / 5 组装 / 6 其他 / **7 仓储**（默认 `include_in_landed=0`，归期间费用，§6.7） |
| `amount` / `currency` | `DECIMAL(18,6)`，汇率换算需要 6 位 |
| `effective_from` / `effective_to` | 区间，哨兵 `9999-12-31 23:59:59.000` |
| `source_type` / `source_id` | 1 手工 / 2 采购单 / 3 分摊 |
| `version` | 成本版本号，写入订单快照 |

约束：`UNIQUE (sku_id, cost_type, effective_to)`、`KEY (sku_id, cost_type, effective_from)`。

**落地成本定义**：`landed_cost = Σ(同币种 cost_type 1..6)`，由 `CostCalculator` 在取快照时计算并换算到结算币种；`product_sku.standard_cost` 只是"采购成本"的冗余快查值，**不得**用于利润计算。

### 4.5 货源 `product_sku_source`（支撑 D3）

`(sku_id, supplier_code, supplier_sku, purchase_price, currency, priority, lead_time_days, effective_from, effective_to)`，`UNIQUE (sku_id, supplier_code, effective_to)`。

规则：主供 `priority=1`，备供 `priority=2...`；换供应商 = 旧行 `effective_to` 置为切换时刻 + 新行插入，同一事务；**不修改 `product_sku.id`**。

### 4.6 关务 `product_sku_customs`（业务 P0-3）

| 字段 | 说明 |
|---|---|
| `sku_id` / `dest_country` | `dest_country='*'` 表示默认口径，具体国家可覆盖（`UNIQUE (sku_id, dest_country)`） |
| `origin_country` | 原产国，ISO-3166-1 alpha-2 |
| `hs_code` | HS 编码（字符串，模板默认值可被覆盖） |
| `declare_name` / `declare_name_local` | 申报英文品名 / 本地语品名 |
| `declare_price` / `declare_currency` | 申报价 + 币种（**必须与售价解耦**，申报价常低于售价） |
| `material` / `usage_desc` | 材质 / 用途（欧盟海关必填项） |
| `legal_unit` / `legal_unit_qty` | 法定计量单位（PCS/KG/M…）与数量 |
| `is_battery` / `battery_type` / `is_dangerous` / `un_no` | 电池与危品标记、UN 编号 |
| `license_required` | 是否需许可证 |

解析顺序：精确 `dest_country` → 回退 `'*'`；两者都缺则该 SKU 不允许发往该市场（刊登与下单前置校验）。

### 4.7 合规 `product_sku_compliance`（业务 P0-4，分市场）

| 字段 | 说明 |
|---|---|
| `sku_id` / `market` / `cert_type` | 如 `(10086, 'EU', 'CE')`、`(10086, 'JP', 'PSE')` |
| `status` | 0 待提交 / 1 已提交 / 2 生效 / 3 过期 / 4 拒绝 |
| `cert_no` / `file_url` | 证书编号 / 附件 |
| `valid_from` / `valid_to` | 资质有效期（业务真实日期，**不用哨兵**） |

**区间不重叠不变量**：同一 `(tenant_id, sku_id, market, cert_type)` 的 `[valid_from, valid_to]` 区间不得重叠；由 `ComplianceService` 写入时校验（MySQL 无 partial unique index，只能应用层 + 并发用 `SELECT ... FOR UPDATE` 锁 `product_sku` 行）。`UNIQUE (sku_id, market, cert_type, valid_from)` 兜底防同起点重复。

`product_sku.compliance_status` 是汇总值，由事件驱动重算。**v2.2 汇总口径（修 S-3）**：只统计该 SKU **当前在售市场**——取 `shop_channel_sku` 未失效映射对应的 `shop_info.marketplace` 去重集合；对每个市场校验其全部 `cert_type` 是否均 `status=2 生效` 且 `valid_to >= today`；全部市场通过才置 `0 合规`，任一不通过置 `1 不合规`，无在售市场置 `2 未上架`。**不在售市场的过期资质不计入**（避免"历史市场过期拖累在售商品"）。

**v2.3 一期降级口径（修 N-7）**：一期只交付 product 域，**L4（shop 域）尚不存在**，重算任务取不到任何 `shop_channel_sku` 有效映射，"在售市场集合"按**空集**处理：

1. 一期内新建 SKU 或资质变更触发重算后，`product_sku.compliance_status` **恒置 `2 未上架`**（DDL 默认值同步由 0 改为 2，保证未跑重算前落库值也正确）；**不做合规／不合规判定、不阻断**一期主数据维护、成本/关务/组合装与快照 RPC 验收；
2. 二期 shop 域上线且存在有效 L4 映射后，由 `PRODUCT_COMPLIANCE_CHANGED` / `SHOP_CHANNEL_SKU_CHANGED` 事件触发重算，**自动切换**为上述"按在售市场判定"口径；汇总状态可被事件反复重算覆盖，**无需数据迁移、不做人工刷数**；
3. **字典拆分（v2.3）**：资质行状态沿用 `product_compliance_status`（`product_sku_compliance.status`：0 待提交 / 1 已提交 / 2 生效 / 3 过期 / 4 拒绝）；SKU 汇总状态使用独立字典 **`product_sku_compliance_status`**（0 合规 / 1 不合规 / **2 未上架（含一期无 L4）**），两者不得混用（附录 B）。

### 4.8 组合装 `product_sku_bundle`（业务 P0-6，固化规则）

**二选一结论（固化为规则，不再讨论）**：

> 组合装（`sku_type=3`）**不持有独立物理库存**，`stock_mode` 恒为 2（成分推导）。可用量 = `MIN(floor(成分可用量 / qty))`。若业务需要独立备货，**必须新建一个备货型单品 SKU**，不得给组合装加库存。

| 规则项 | 口径 |
|---|---|
| 库存 | 成分推导（不建独立库存，不做两层盘点） |
| 拣货 | 订单行按 BOM 展开为成分拣货任务；**不拆子订单**，只拆拣货明细 |
| 定价 | 组合装整体定价（`shop_channel_sku_price` 挂在组合装 SKU 上）；成分价格仅作成本核算，不作为售价 |
| 报关 | `customs_mode`（**已落列**：`product_sku.customs_mode`，组合装成分可覆盖于 `product_sku_bundle.customs_mode`）：1 按成分分别申报（拆包）/ 2 按组合装整体申报。**v2.3 修正默认值（N-3）**：`product_sku.customs_mode` 列默认 **2**（非组合装固定整体申报）；组合装 SKU 创建时由 Service **显式写入 1**（默认按成分），业务明确选择整体申报时写 2；`product_sku_bundle.customs_mode` 为成分行级覆盖，列默认 1。取数为 `bundle.customs_mode` → 回退 `bundleSku.customs_mode` |
| 成本 | `landed_cost = Σ(成分 landed_cost × qty) + 组装成本(cost_type=5)`；**仓储费(cost_type=7)默认不计入**（§6.7） |
| BOM 版本 | `bom_version` 单调递增；订单行快照记录 `bomVersion` + 成分明细 JSON，成分后续变更不影响历史订单 |

表结构：`(bundle_sku_id, component_sku_id, qty, sort, bom_version, customs_mode, effective_from, effective_to)`。

**约束（v2.2 统一为单一口径，修 S-4）**：

1. `UNIQUE (bundle_sku_id, component_sku_id, effective_to)`、`KEY (component_sku_id)`、`qty > 0`；
2. **禁止自引用**：`bundle_sku_id != component_sku_id`；
3. **禁止环**：BOM 图必须为有向无环图（保存时做拓扑检测）；
4. **展开深度 ≤ 3（含自身为第 1 层）**，即组合装 → 组合装最多再嵌 1 层；超过则拒绝保存；
5. 库存推导、拣货展开、成本汇总均以**叶子成分**计算，中间层组合装不参与库存。

> 说明：v2.1 §4.8 同时写了"深度上限 3 层"与"嵌套不超过 2 层"，两者口径冲突；v2.2 起以第 4 条为准，其余表述作废。

### 4.9 履约模式承载方案（业务 P0-5，v2.2 定死，修 M-4）

#### 4.9.1 问题

v2.1 把 `fulfillment_mode` 作为 L3 单值，但真实业务是"同一款商品在美国店走 FBA、在日本店走 FBM"；同时 I-12 禁止为换履约模式新建 L3。单值 + 禁止新建 = 死结。

#### 4.9.2 定死方案（不再二选一）

> **`product_sku.fulfillment_mode` 只是默认值；实际履约模式由 `shop_channel_sku.fulfillment_mode` 承载。**
> 理由：履约模式本质是「**渠道 × 商品**」的属性（取决于店铺所在市场、平台仓覆盖、清关方式），而不是商品固有属性；L4 天然是"渠道 × SKU"的粒度，且已有 `(shop_id, seller_sku)` 有效区间，可直接表达"3 月前走 FBM、3 月起切 FBA"。

| 层 | 字段 | 语义 | 生效规则 |
|---|---|---|---|
| L3 `product_sku` | `fulfillment_mode` | **缺省值**，仅用于"尚未刊登"或"L4 未配置"时兜底 | 优先级最低 |
| L4 `shop_channel_sku` | `fulfillment_mode` | **实际履约模式**，按店铺/市场/区间 | 优先级最高（I-15） |
| 扩展（三期可选） | `product_sku_fulfillment` | 同市场双轨（FBA + FBM 并存、多仓优先级） | 仅在需要"同市场多模式分流"时启用 |

取值链：`shop_channel_sku.fulfillment_mode` → `product_sku.fulfillment_mode` → 报错进异常池（不猜）。

`product_sku_fulfillment`（**本期不建**，三期按需）：`(sku_id, market, fulfillment_mode, warehouse_ref, priority, enabled, effective_from/to)`，`UNIQUE (sku_id, market, fulfillment_mode, priority, effective_to)`。

#### 4.9.3 各模式影响

| `fulfillment_mode` | 含义 | 影响 |
|---|---|---|
| 1 FBA | 平台仓发货 | 库存归平台，`fnsku` 仅作贴标；拆单按平台仓 |
| 2 FBM | 自发货 | 库存归我方仓，走多仓分配 |
| 3 3PL | 第三方海外仓 | 同 FBM，仓库外置 |
| 4 POD | 按单生产 | 无现货库存，`sku_type=2`，履约时长按生产周期；定制参数见 §4.10 |
| 5 预售 | 延迟发货 | `presale_days` 必填，允许超承诺发货期，拆单不因"未到货"报异常 |

#### 4.9.4 与 I-12 的关系

切模式只改 `shop_channel_sku.fulfillment_mode`（区间切换：旧行 `effective_to` + 新行，同一事务），`product_sku.id` 与 `sku_code` 均不变 —— 与 I-12 完全兼容，无需新建 L3。

> **v2.3 补充（N-6 / D9）：切模式不影响价目。** 模式区间切换会产生新的 `shop_channel_sku.id`，但 `shop_channel_sku_price` **不以 `channel_sku_id` 为键**，而以稳定业务身份 `(tenant_id, shop_id, seller_sku, currency)` + 自身有效区间为键（§5.4）。价目与履约模式是两条独立时间轴，切模式时**不需要同事务复制价目**，按成交时刻各自做区间匹配即可。

### 4.10 POD 定制参数（业务 P0-8 / M-1，v2.2 新增）

#### 4.10.1 定位（定死）

> **定制参数属订单行，不进变体维度、不落 L3、不进 `product_variant_attr`。**

理由：

- 定制内容是**买家在成交时给出的输入**（图案、文字、位置、工艺），不是可穷举的规格；穷举进变体会导致变体数量等于订单数（`attrs_hash` 唯一约束直接爆炸）。
- 同一 SKU 可承接任意多次不同定制 → 若进变体，`sku_code` 随订单线性增长，违反 I-12。
- 定制参数必须随订单冻结，事后改模板不能影响历史订单 → 只能进快照。
- 需要可预先穷举、影响库存与定价的规格（颜色/尺码/材质）仍属 L2 变体维度（§3.4）。

#### 4.10.2 参数结构

订单行 `snapshot_json.customParams`（单行多定制时可存数组 `customParams[]`）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `designFileId` | Long | 设计文件 id（`infra_file.id`），POD 必填 |
| `text` | String(200) | 定制文字（如有） |
| `position` | String(64) | 定制位置/坐标，如 `front_center` 或 `x=120,y=80,w=300,h=200` |
| `printMethod` | String(32) | 印刷工艺，字典 `product_print_method`：DTG / DTF / 刺绣 / UV / 热转印 |
| `previewUrl` | String(512) | 效果图地址（成交时冻结，不可回源重生成） |

扩展字段（可选，按业务开启）：`textFont`、`textColor`、`sizeSpec`（定制尺寸）、`extraFee`（定制加价，便于对账时拆分费用）。

#### 4.10.3 链路与落库

```
买家下单（含定制文件） → 抓单/接口接收
  → ① 设计文件落 infra_file，得 designFileId
  → ② 生成 previewUrl 并冻结（不依赖后续模板变更）
  → ③ order_order_item.custom_snapshot 摘要列（is_custom / design_file_id / print_method）+ snapshot_json.customParams
  → ④ 生产任务（三期）按 designFileId 取图，按 printMethod 排产
```

落库位置（v2.2）：

| 位置 | 内容 | 用途 |
|---|---|---|
| `order_order_item.is_custom` | 0/1 | 报表与排产筛选（独立列，可索引） |
| `order_order_item.custom_design_file_id` | Long | 生产取图直连，避免解析 JSON |
| `order_order_item.snapshot_json.customParams` | 全量结构 | 历史回溯、客诉举证、重印 |

#### 4.10.4 校验规则

- `sku_type=2`（按单生产）或 `fulfillment_mode=4`（POD）时，订单行必须含 `customParams.designFileId` 且 `printMethod` 非空，否则进 `order_parse_exception`（`fail_type=5 定制参数缺失`）。
- `sku_type!=2` 且 `fulfillment_mode!=4` 却收到 `customParams` → 记录告警但不阻断（渠道误标）。
- `previewUrl` 落库后**不重新生成**；文件生命周期由 infra 文件服务管理，订单归档前不可删除。

---

## 5. L4 渠道标识层（`shop` 域）

### 5.1 `shop_info`（最小店铺主档）

`(shop_code, shop_name, platform, marketplace, country_code, currency, settle_currency, timezone, status)`，`UNIQUE (tenant_id, shop_code)`。

`currency` = 平台结算币种（USD/JPY/EUR），`settle_currency` = 我方记账币种（CNY）。店铺授权凭证表本期不建（二期随抓单对接补），此处仅标注为二期缺口。

### 5.2 `shop_channel_listing`（平台父体 / 变体系列）

`(shop_id, platform, marketplace, parent_sku, parent_asin, variation_theme, non_varying_snapshot, status, effective_from/to)`。

- `UNIQUE (shop_id, parent_sku, effective_to)`：同一店铺同一 parent SKU 至多一条未失效。
- `KEY (shop_id, platform, parent_asin)`。
- `variation_theme` 平台创建后不可改 → 需调整时**新建 listing + 新映射**，旧行 `effective_to` 置为切换时刻（v1 规则保留）。
- `non_varying_snapshot` 是**本层自有配置**（品牌/商品类型/款式/型号名），不属于产品主数据，允许 JSON。

### 5.3 `shop_channel_sku`（修正 v1 的键错误）

v1 缺陷：表内只有 `listing_id`，却定义 `UK (shop_id, seller_sku, effective_from)`、`IDX (shop_id, platform, child_asin)` —— 引用不存在的列。v2 显式冗余 `shop_id` / `platform` / `marketplace`，并由 `ChannelSkuService` 在写入时从 listing 带出并校验一致（listing 不允许跨店迁移，该不变量写入文档）。

| 字段 | 说明 |
|---|---|
| `listing_id` | 所属父体 |
| `shop_id` / `platform` / `marketplace` | **冗余**：抓单解析热路径必需，避免 join |
| `product_id` | L3 productId，唯一允许的跨域引用 |
| `seller_sku` | MSKU，抓单主标识 |
| `child_asin` / `fnsku` | 平台子 ASIN / FBA 贴标码 |
| `fulfillment_mode` | **实际履约模式**（v2.2 新增，I-15）：1 FBA / 2 FBM / 3 3PL / 4 POD / 5 预售；按店铺/市场表达，切换走区间 |
| `status` | 刊登状态，不回灌 L3 |
| `effective_from` / `effective_to` | 区间，哨兵 `9999-12-31 23:59:59.000` |

索引：

```sql
UNIQUE KEY uk_shop_sku_open (shop_id, seller_sku, effective_to)  -- 至多一条未失效（I-5）
KEY idx_shop_sku_from (shop_id, seller_sku, effective_from)      -- 按成交时间回溯
KEY idx_shop_asin (shop_id, platform, marketplace, child_asin)
KEY idx_product (tenant_id, product_id)                          -- 反查"该 SKU 挂在哪些店"
```

**语义**：区间表，只增不改，**不提供 delete 接口**，`deleted` 恒 0（I-6）。改绑 = 旧行 `effective_to=now` + 新行插入，同一事务。

### 5.4 `shop_channel_sku_price`（渠道价目，业务 P0-1；v2.3 改键修 N-6 / D9）

| 字段 | 说明 |
|---|---|
| `shop_id` / `seller_sku` / `marketplace` | **价目业务键（v2.3）**：`seller_sku`（MSKU）与 `shop_channel_sku.seller_sku` 同源冗余，`shop_id`/`marketplace` 以便按店铺批量取价；写入时校验该 `(shop_id, seller_sku)` 存在有效渠道映射。**不再以 `channel_sku_id` 为键、表中不保留该列**（原因见下「改键说明」） |
| `currency` | 售卖币种（USD/JPY/EUR…） |
| `list_price` / `sale_price` / `min_price` | 划线价 / 促销价 / 底价（`DECIMAL(18,6)`） |
| `tax_inclusive` / `tax_rate` | 是否含税价（**0 价外税 US/CA / 1 价内税 EU/JP**，v2.3 起快照到订单 `tax_inclusive`，见 N-4/I-14）、税率 |
| `effective_from` / `effective_to` | 区间，哨兵 |

约束（v2.3 改键）：`UNIQUE (tenant_id, shop_id, seller_sku, currency, effective_to)`、`KEY (shop_id, marketplace, currency, effective_from)`。

规则：

- L3 **不含任何售价字段**（I-9）；同一 SKU 在多市场多币种各有价目行；下单时按 **`(shop_id, seller_sku, currency, occurredAt)`** 匹配成交时刻有效价目区间，取不到则进异常池，不做默认值兜底。
- **价目与履约模式是两条独立时间轴**：价目按自己的 `effective_from/to` 调价；`shop_channel_sku` 按自己的区间切模式/改绑。抓单时分别按 `occurredAt` 匹配，互不依赖。
- **切履约模式不复制价目（N-6 定死）**：模式切换插入新的 `shop_channel_sku` 区间行（新 `id`），但 `(shop_id, seller_sku, currency)` 身份不变，价目行继续有效；**禁止**在切模式事务中复制价目（复制会产生重复区间与双重取价风险）。
- 价目表仍属**区间/流水族**（I-6）：只增不改不删，调价 = 旧行 `effective_to` 置切换时刻 + 新行插入，同一事务。

> **改键说明（N-6 问题与裁决，详见 §11 D9）**：v2.2 价目 UK 为 `(channel_sku_id, currency, effective_to)`，而 `channel_sku_id` 指向模式区间行；切模式按区间族必然产生新行新 id，价目随即与新 id 断链（历史价挂在旧 id、新行无价）。v2.3 采用「价目键改为稳定渠道业务身份」方案；备选「切模式时同事务把价目复制到新 `channel_sku_id`」被否决（复制放大、价目历史被模式区间切碎、且未来任何区间属性切换都要重复复制）。订单行上的 `order_order_item.channel_sku_id` **保留**——它记录成交时刻命中的模式区间行，属订单快照引用，不参与价目寻址。

### 5.5 `shop_fx_rate`

`(from_currency, to_currency, rate, rate_type, effective_date)`，`UNIQUE (tenant_id, from_currency, to_currency, rate_type, effective_date)`。`rate_type`：1 平台结算汇率 / 2 银行 / 3 手工。取汇率规则：按 `effective_date <= 成交日` 取最近一条，缺失则取前一日，仍缺则报错进异常池。

### 5.6 抓单解析契约与缓存

```
抓单报文 (shop_id, seller_sku / child_asin / fnsku, 成交时间 occurred_at)
  → ① ShopChannelSkuApi.resolveBatch(批量, 带 occurred_at)  [命中缓存]
       返回 productId / channelSkuId / fulfillmentMode(L4 实际值，N-2)
  → ② ProductSkuApi.getSkuSnapshotList(批量)                [命中缓存]
       仅取成本/关务/合规/重量等主数据快照；其 fulfillmentMode 是 L3 默认值，不覆盖①
  → 订单行落库：fulfillment_mode = ①.fulfillmentMode（兜底语义见下）+ 独立列 + snapshot_json
  → ③ 库存占用 → 拆单 → 拣货 → 发货 → 报关 → 成本 → 利润 → 售后
```

解析优先级：`seller_sku`（最可靠）→ `child_asin` → `fnsku`；三者都未命中进 `order_parse_exception`（`fail_type=1`），**禁止按 SKU 字符串规则截取硬解**（v1 反模式 6 保留）。

**`fulfillment_mode` 取值与兜底语义（v2.3 定死，修 N-2 / I-15）**：

1. 正常路径：订单行 `fulfillment_mode` **必须**取 ① `ChannelResolveRespDTO.fulfillmentMode`（成交时刻 `shop_channel_sku` 区间行的值，非空），快照记 `fulfillmentSource=L4`；
2. 兜底路径：仅当命中的 L4 区间行该字段为空（历史脏数据）或一期直连无 L4 的过渡场景，才允许取 ② `SkuSnapshotRespDTO.fulfillmentMode`（L3 默认值），此时快照记 `fulfillmentSource=L3_DEFAULT` 并打 WARN 监控告警，供二期数据修复；
3. 未命中任何渠道映射（`matchType=NONE`）→ 进 `order_parse_exception`，**不得**用 L3 默认模式猜测落单。

---

## 6. 订单与履约层（三期）

### 6.1 四层结构

```
order_order（父订单：一个平台订单一条）
  ├─ order_order_item（订单行：一个 productId 一行，挂 SKU 快照）
  ├─ order_sub_order（子订单：一次可独立履约的集合）
  │     ├─ order_package（包裹：一次装箱，可含多个订单行）
  │     │     └─ order_shipment（发货单）+ order_shipment_item（发货明细，支持部分发货）
  │     └─ 1:N package（部分发货、报关拆包）
  └─ order_after_sale（补发/换货：生成新子订单 + 新包裹）
```

层级原则：**拆单只拆到子订单，包裹与发货单在子订单之下**；`order_order_item.sub_order_id` 在拆分后回填，未拆分时为空。

### 6.2 八类拆分原因与落点（业务 P0-7）

| 拆因 | 触发条件 | 拆到哪一层 | 说明 |
|---|---|---|---|
| 缺货拆单 `OUT_OF_STOCK` | 行可用量 < 订购量 | 子订单 | 可发部分先发，缺货部分留待补货 |
| 多仓分配 `MULTI_WAREHOUSE` | 行库存分布在多个仓 | 子订单 | 按仓拆，同仓合单 |
| 组合装拆成分 `BUNDLE_SPLIT` | 组合装行 | **拣货明细**（不拆子订单） | 见 §4.8 |
| 报关拆包 `CUSTOMS_SPLIT` | 单包裹申报要素冲突/超限 | 包裹 | 子订单不变，包裹拆多件 |
| 部分发货 `PARTIAL_SHIP` | 已分配量 < 订购量 | 包裹 | 多次发货，每次一个包裹 |
| 补发换货 `AFTER_SALE` | 售后工单 | 新子订单 + 新包裹 | `order_after_sale` 关联原订单行 |
| 预售延迟 `PRESALE_DELAY` | `fulfillment_mode=5` | 子订单 | 独立发货时效，不触发超期告警 |
| 平台/店铺维度 | — | **不拆** | 同店铺内统一履约；跨店不共单 |

`order_sub_order.split_reason` 存逗号分隔多值（一个子订单可能同时因缺货 + 多仓拆出），便于报表归因。

### 6.3 表结构要点

| 表 | 关键字段 |
|---|---|
| `order_order` | `shop_id`、`platform_order_no`（`UNIQUE (shop_id, platform_order_no)`）、`order_lang`、`currency`、`fx_rate`、`settle_currency`、`goods_amount`、`discount_amount`、`shipping_amount`、`tax_amount`、**`tax_inclusive`**（v2.3：0 价外税／1 价内税）、**`pay_amount`（买家含税实付总额，I-14）**、`settle_amount`、**费用汇总**（`commission_amount` / `fulfillment_fee_amount` / `payment_fee_amount` / `other_fee_amount`，由 `order_order_fee` 聚合）、`buyer_country`、`pay_time`、`ship_deadline`、`presale`、`status` |
| `order_order_item` | `order_id`、`sub_order_id`、`product_id`、`seller_sku`、`channel_sku_id`（成交时模式区间快照引用，不参与价目寻址，N-6）、`qty`、`unit_price`、**`goods_amount`**、**`discount_amount`**、**`shipping_amount`**、**`allocated_fee`**（v2.3 重定义：仅限收入侧价外附加白名单，§6.6.2/§6.7.4）、`currency`、`fx_rate`、`settle_currency`、`unit_landed_cost`、`tax_amount`、`tax_rate`、**`tax_inclusive`**、`order_lang`、`fulfillment_mode`（来源 `ChannelResolveRespDTO`，N-2）、`sku_type`、`bom_version`、`product_version`、**`is_custom` / `custom_design_file_id`**、`snapshot_json`（含 `fulfillmentSource`）、`status` |
| `order_sub_order` | `order_id`、`sub_no`、`split_reason`、`warehouse_ref`（外置）、`fulfillment_mode`、`expect_ship_time`、**金额汇总**（`goods_amount` / `discount_amount` / `shipping_amount` / `allocated_fee` / `tax_amount` / **`pay_amount`**（v2.3 由 `payable_amount` 改名统一，N-5）/ `refunded_amount`）、`status` |
| `order_order_fee` | **v2.2 新增**：`order_id`、`fee_type`（1 平台佣金 / 2 履约配送费 / 3 支付手续费 / 4 仓储费 / 5 广告分摊 / 6 其他）、`amount`、`currency`、`fx_rate`、`settle_amount`、`charge_time`、`source`、`settle_month` |
| `order_package` | `sub_order_id`、`order_id`、`package_no`、`tracking_no`、`carrier`、`weight_g`、`length_mm/width_mm/height_mm`、`customs_split`、`status` |
| `order_shipment` | `package_id`、`order_id`、`sub_order_id`、`shipment_no`、`ship_time`、`delivered_time`、`status` |
| `order_shipment_item` | `shipment_id`、`order_item_id`、`qty` |
| `order_after_sale` | `order_id`、`order_item_id`、`type`（1 补发 / 2 换货 / 3 退货退款）、`new_order_item_id`、`qty`、`refund_amount`、`reason`、`status` |
| `order_parse_exception` | `shop_id`、`platform_order_no`、`raw_payload`、`fail_type`（1 解析失败 / 2 SKU 不存在 / 3 价格缺失 / 4 其他 / **5 定制参数缺失**）、`fail_msg`、`retry_count`、`status` |

### 6.4 订单快照字段清单（业务 P0-8）

划分原则（替代 v1 的"一个 JSON 全塞"）：**要查询/聚合/对账的字段独立成列；其余进 `snapshot_json`；两者一次写入、永不再算。**

| 独立列（可查询） | JSON 内字段（展示/回溯） |
|---|---|
| `currency`、`fx_rate`、`settle_currency`、`unit_price`、`goods_amount`、`discount_amount`、`shipping_amount`、`allocated_fee`、`unit_landed_cost`、`tax_amount`、`tax_rate`、**`tax_inclusive`**（v2.3）、`order_lang`、`fulfillment_mode`、`sku_type`、`bom_version`、`product_version`、`is_custom`、`custom_design_file_id` | `i18nName`、`dims{length,width,height,weightG}`、`customs{originCountry,hsCode,declareName,declarePrice,declareCurrency,legalUnit,isBattery,isDangerous}`、`compliance[{market,certType,status,validTo}]`、`bundleComponents[{skuId,qty,cost}]`、**`customParams{designFileId,text,position,printMethod,previewUrl}`**（多定制时为数组）、`parentListing{parentSku,parentAsin,variationTheme}`、**`fulfillmentSource`（`L4` / `L3_DEFAULT`，v2.3 修 N-2）**、`images[]` |

规则：

- 快照是**唯一允许的冗余位置**（I-4），不可回写主数据。
- `product_version` 记录成交时 `product_sku.version`，用于事后核对"这个价格/重量是基于哪一版主数据"。
- 组合装行的 `bundleComponents` 必须落库，成分后续变更不影响历史订单的拣货与成本追溯。
- 父体信息只作为 `parentListing` 展示字段，不参与任何计算（I-1）。
- **`customParams` 必须落库且不可重算**（I-13）：`designFileId` 与 `previewUrl` 在成交时刻冻结，行内同时冗余 `is_custom` / `custom_design_file_id` 两列，便于排产筛选而不必解析 JSON。
- **税费快照（v2.3 修 N-4）**：`tax_inclusive` 必须随价目配置快照到订单行与父订单（抓单报文自带税口径时以报文为准并与价目配置核对，不一致进告警）；价外税订单 `tax_amount` 为外加项，价内税订单 `tax_amount` 是 `goods_amount` 内的税额拆分（memo），两种口径不得混加（I-14）。
- **履约模式来源快照（v2.3 修 N-2）**：行 `fulfillment_mode` 取 `ChannelResolveRespDTO.fulfillmentMode`，同时在 JSON 记 `fulfillmentSource=L4`；走 L3 默认值兜底时记 `L3_DEFAULT` 并告警（§5.6）。

`snapshot_json` 建议 Schema（示例）：

```json
{
  "i18nName": "Custom Tee - Black",
  "dims": { "length": 300, "width": 220, "height": 20, "weightG": 350 },
  "customParams": {
    "designFileId": 900123,
    "text": "Happy Birthday",
    "position": "front_center",
    "printMethod": "DTG",
    "previewUrl": "https://cdn.example.com/pod/preview/900123.png"
  },
  "customs": { "originCountry": "CN", "hsCode": "6109100021", "declareName": "COTTON T-SHIRT",
               "declarePrice": 5.2, "declareCurrency": "USD", "legalUnit": "PCS", "isBattery": 0, "isDangerous": 0 },
  "compliance": [ { "market": "EU", "certType": "CE", "status": 2, "validTo": "2028-06-30" } ],
  "bundleComponents": [],
  "parentListing": { "parentSku": "TSHIRT-PARENT", "parentAsin": "B0XXXXXX", "variationTheme": "ColorSize" },
  "fulfillmentSource": "L4",
  "images": [ "https://cdn.example.com/sku/10086-1.jpg" ]
}
```

### 6.5 四套状态机与字典

| 层级 | 状态（字典编码） | 迁移约束 |
|---|---|---|
| 父订单 | `order_status`：0 待付款 / 10 已付款 / 20 待拆分 / 30 已拆分 / 40 履约中 / 50 部分发货 / 60 已发货 / 70 已完成 / 80 已关闭 / 90 退款 | 50/60 由子订单聚合推导；80 需全部子订单关闭 |
| 子订单 | `order_sub_status`：0 待分配 / 10 已分配 / 20 拣货中 / 30 待发货 / 40 已发货 / 50 已完成 / 60 已取消 | 取消需释放库存 |
| 包裹 | `order_package_status`：0 待打包 / 10 已打包 / 20 已交运 / 30 运输中 / 40 已签收 / 50 异常 | 异常需人工介入 |
| 发货单 | `order_shipment_status`：0 待发货 / 10 已发货 / 20 已签收 / 30 已退回 | — |

聚合规则：父订单状态**不手工维护**，由子订单状态机聚合事件重算（避免双写不一致）。

平台刊登状态与内部生命周期状态分离：`shop_channel_sku.status`（刊登）↛ `product_sku.lifecycle_status`（内部上架/停售），两者互不自动同步，只通过事件与规则表驱动（§9.5）。

### 6.6 拆单金额分摊规则（业务 P0-7 / M-2，v2.2 新增）

#### 6.6.1 为什么必须分摊

拆单后子订单必须能独立对账、独立退款、独立算利润。若金额只挂在父订单，部分发货/部分退款时无法判断"这一单该退多少、该确认多少收入"，对账只能靠人工。因此**金额必须随拆单分摊到子订单与订单行**。

#### 6.6.2 四类金额的分摊口径（v2.3 修 N-1 / N-4）

| 金额 | 分摊对象 | 算法 | 理由 / 入口边界 |
|---|---|---|---|
| 行级折扣 `discount_amount`（订单级优惠券/满减/活动） | 订单行 | **按行成交金额占比**：`行折扣 = 订单折扣总额 × (行 goods_amount / Σ行 goods_amount)` | 与平台账单口径一致（Amazon 按行分摊促销） |
| 运费 `shipping_amount` | 订单行 | 优先取平台**行级运费**（报文自带）；缺失时按**行金额占比**分摊；纯运费单（无行）挂父订单 | 平台报文常带行级运费，优先用真实值 |
| 价外附加费 `allocated_fee`（**v2.3 重定义，修 N-1**） | 订单行 | 仅对白名单项目（**向买家收取的价外附加**：礼品包装费、加急/特殊操作费、未并入 `unit_price` 的定制加价等）按**行应付基数占比**（`goods_amount - discount + shipping`）分摊；`allocated_fee ≥ 0`，构成 `pay_amount` 的**收入加项** | **三入口互斥（§6.7.4）**：① 支付手续费唯一入口 `order_order_fee(fee_type=3)`，**禁止**进 `allocated_fee`；② 包材/包装材料采购成本唯一入口 `product_sku_cost(cost_type=4)` 进 `landed_cost`，**禁止**再以「包装费」进 `allocated_fee` 或费用表；③ 佣金/配送/仓储/广告唯一入口 `order_order_fee(1/2/4/5)`；④ 我方承担的零星费用不得用 `allocated_fee` 负数挂账，必须归入成本或 `order_order_fee(fee_type=6)`，无法归类的进人工费用台账（四期） |
| 税费 `tax_amount`（**v2.3 明确，修 N-4**） | 订单行/父订单 | **不做占比分摊**：优先直接取平台报文的行级税额；缺失时按 `tax_rate` 与行税基计算。`tax_inclusive=0`（价外税 US/CA）：税基为 `goods - discount + shipping`，税额在价外**加项**计入 `pay_amount`；`tax_inclusive=1`（价内税 EU/JP）：`goods_amount` 已含税，`tax_amount` 仅为**内含税额拆分（memo）**，不计入 `pay_amount` 加项 | 价外税由买家承担、平台代收代缴，不进我方损益；价内税构成含税收入的一部分，算净利时需从收入拆出（§6.7.3）。口径随 `tax_inclusive` 快照，禁止跨订单混用 |

**尾差处理（定死）**：分摊后逐行四舍五入到 `DECIMAL(18,6)`，差额（`总额 - Σ分摊`）**全部归入金额最大的那一行**；若并列最大，归 `order_item_id` 最小的行。**禁止**把尾差留在父订单，否则 I-14 金额守恒断言失败。税费尾差并入同口径最大行，但**价内税 memo 尾差不得调整 `pay_amount`**（只调整 `tax_amount` 拆分本身）。

#### 6.6.3 分摊到子订单

子订单金额 = 该子订单包含的订单行金额之和（**先分摊到行，再按行汇总到子订单**，不做二次分摊，避免双重取整；v2.3 字段统一为 `pay_amount`，修 N-5，并补税费分支，修 N-4）：

```
sub.goods_amount     = Σ item.goods_amount
sub.discount_amount  = Σ item.discount_amount
sub.shipping_amount  = Σ item.shipping_amount
sub.allocated_fee    = Σ item.allocated_fee
sub.tax_amount       = Σ item.tax_amount
-- 价外税（tax_inclusive=0）：
sub.pay_amount       = sub.goods_amount - sub.discount_amount + sub.shipping_amount
                       + sub.allocated_fee + sub.tax_amount
-- 价内税（tax_inclusive=1）：tax_amount 已含在 goods_amount 内，不另加
sub.pay_amount       = sub.goods_amount - sub.discount_amount + sub.shipping_amount
                       + sub.allocated_fee
```

> 同一父订单的 `tax_inclusive` 以父订单快照为准（跨境电商同一订单同一税区，不允许行级标志不一致；若报文行级不一致，进告警并以父订单店铺配置为准重算）。父订单 `order_order.pay_amount = Σ sub.pay_amount`（未拆单时 `= Σ item.pay_amount`）。

#### 6.6.4 部分发货 / 部分退款

| 场景 | 规则 |
|---|---|
| 部分发货 | 子订单金额不变；包裹/发货单只记录数量，金额仍按订单行确认（收入按发货数量逐步确认，属财务口径，不在本表强算） |
| 部分退款 | `order_after_sale.refund_amount` 记录本次退款；冲减顺序**定死为：优惠 → 运费 → 商品 → 税**（先把优惠退掉，避免"退了商品还留着优惠"导致负毛利；价外税随商品按比例退回，价内税冲减含税收入拆分）；父订单 `refunded_amount` 累加，`pay_amount - refunded_amount >= 0` 恒成立 |
| 全额退款 | 父订单 `status=90`，所有子订单取消，金额全部冲减；费用表（§6.7）按平台账单冲回 |

**守恒断言（I-14，v2.3 含税费分支与字段改名）**：

1. 逐行/父订单（容差 0.01，分摊尾差已归最大行后内部容差为 0）：
   - 价外税订单（`tax_inclusive=0`）：`Σ item.goods_amount − Σ item.discount_amount + Σ item.shipping_amount + Σ item.allocated_fee + Σ item.tax_amount == order.pay_amount`；
   - 价内税订单（`tax_inclusive=1`）：`Σ item.goods_amount − Σ item.discount_amount + Σ item.shipping_amount + Σ item.allocated_fee == order.pay_amount`，且 `0 <= Σ item.tax_amount <= Σ item.goods_amount − Σ item.discount_amount`（memo 拆分约束）；
2. `Σ sub.pay_amount == order.pay_amount`；
3. 任意时点 `order.refunded_amount <= order.pay_amount`；
4. **费用不双扣（N-1）**：同一笔费用在 `product_sku_cost`（landed）、`order_order_fee`、`allocated_fee` 三个入口中至多出现一次，校验规则见 §6.7.4 与 §10.3。

### 6.7 费用与利润口径（M-5，v2.2 新增）

#### 6.7.1 费用表 `order_order_fee`

平台佣金、履约配送费、支付手续费、仓储费**不随行产生**（按订单或按月结算），因此独立成表，不塞进订单行：

| 字段 | 说明 |
|---|---|
| `order_id` | 所属订单（按月费用可为空，见下） |
| `fee_type` | 1 平台佣金 / 2 履约配送费（FBA/3PL）/ 3 支付手续费 / 4 仓储费 / 5 广告分摊 / 6 其他 |
| `amount` / `currency` / `fx_rate` / `settle_amount` | 原币金额、汇率、结算币种金额 |
| `charge_time` | 费用发生时间（平台账单时间） |
| `source` | 来源：`PLATFORM_BILL` / `MANUAL` / `ALLOCATED` |
| `settle_month` | 结算月份（`2026-12`），仓储费等期间费用按月挂靠 |

约束：`KEY (tenant_id, order_id, fee_type)`、`KEY (tenant_id, settle_month, fee_type)`。同一订单同一费用类型允许**多条**（如分次收取），故不加唯一键，靠 `source + charge_time` 去重。

#### 6.7.2 仓储费的归属（定死）

> **仓储费归期间费用，默认不计入 `landed_cost`。**

- `product_sku_cost.cost_type` 增 **7 仓储**，但该类型默认 `include_in_landed = 0`（新增列），不参与 `landed_cost` 汇总；
- 理由：仓储费按 SKU × 时间 × 库存量产生，与"卖出多少件"非线性相关，摊入单件成本会随库存波动导致毛利剧烈抖动；应按月汇总进期间费用；
- 若业务要求"库存周转成本进单件成本"，可把该类型 `include_in_landed=1` 并按月分摊写入 `product_sku_cost`（区间为当月），此时同时记 `order_order_fee(fee_type=4)` 会造成重复，**必须二选一**，由租户级配置 `cost.warehouse.includeInLanded` 决定，默认 `false`。

#### 6.7.3 利润公式（v2.3 修订，修 N-1 / N-4）

```
-- 第一步：单行损益口径净收入（结算币种；价外税为代收代付，不进收入）
单行收入基数 = (goods_amount - discount_amount + shipping_amount + allocated_fee) × fx
单行净收入   = tax_inclusive=1 时：单行收入基数 - tax_amount × fx   -- 价内税：从含税售价中拆出税额
               tax_inclusive=0 时：单行收入基数                    -- 价外税：tax 是外加代收项，本就不在基数内
-- 第二步：单行毛利（allocated_fee 是收入加项，不再作为成本扣减；N-1）
单行毛利 = 单行净收入 - unit_landed_cost × qty（已换算结算币种）
-- 第三步：订单净利（平台/期间费用只从 order_order_fee 扣一次）
订单净利 = Σ 行毛利
          - Σ order_order_fee.settle_amount（fee_type IN (1,2,3,5,6)）
          - 期间仓储费 order_order_fee(fee_type=4)（仅当 cost.warehouse.includeInLanded=false，默认）
```

口径说明：

- **平台佣金、FBA 配送费、支付手续费、仓储费全部且仅落 `order_order_fee`**，不落订单行 `allocated_fee`，避免拆单后重复计算（N-1）；
- **`allocated_fee` 是收入侧价外附加科目**（买家承担的礼品包装/加急/定制加价等），已包含在 `pay_amount` 与单行收入中，**禁止再在利润公式中作为成本扣减**（v2.2 公式的「− 行分摊费用（allocated_fee）」一行作废，属重复扣减）；
- **税不进利润扣减项**：价外税是代收代付（收入与税款同额过账），价内税通过「从含税收入拆出 `tax_amount`」处理；v2.2 公式中「− 行分摊税费」的笼统写法作废，统一以本公式分支为准（N-4）；
- 父订单 `commission_amount` / `fulfillment_fee_amount` / `payment_fee_amount` / `other_fee_amount` 为**汇总冗余列**（由费用表聚合写入，只读，不可手工修改）；
- 汇率统一取订单成交时 `fx_rate`（`order_order.fx_rate`），费用表按自身 `fx_rate` 单独换算并落 `settle_amount`，避免汇率二次波动；
- 退款在 `order_after_sale.refund_amount` 冲减收入，费用是否冲回以平台账单为准（`source=PLATFORM_BILL` 的负数行）。

#### 6.7.4 费用三入口互斥矩阵（v2.3 新增，修 N-1，R-13 配套）

订单相关的每一笔支出/加收，**必须且只能**归入下列入口之一；写入服务按「费用实质」路由，禁止同笔费用在两个入口各记一次：

| 入口 | 性质 | 允许收录（白名单） | 明确禁止 |
|---|---|---|---|
| **A. `product_sku_cost`（→ `unit_landed_cost`）** | 商品成本（成交时版本化） | `cost_type` 1 采购 / 2 头程 / 3 关税 / **4 包材（我方采购的纸箱、袋、填充物）** / 5 组装 / 6 其他；7 仓储默认 `include_in_landed=0` | 平台佣金、配送费、支付手续费、广告、平台按月仓储账单（这些走 C）；**买家付的包装服务费**（走 B 收入或 C 的平台收费，不进成本） |
| **B. `order_order_item.allocated_fee`** | **收入侧**价外附加分摊（≥0，计入 `pay_amount`） | 仅：买家承担且平台未并入 `unit_price` 的礼品包装费、加急/特殊操作费、定制加价等 | **支付手续费**（走 C-3）；**包材成本**（走 A-4）；佣金/FBA 配送/仓储/广告（走 C）；我方承担的任何成本性支出（不得用负数挂账） |
| **C. `order_order_fee`** | 平台账单/期间实际费用（成本费用侧） | `fee_type` 1 佣金 / 2 履约配送（FBA、3PL）/ **3 支付手续费（唯一入口）** / 4 仓储（按月，与 A-7 二选一）/ 5 广告 / 6 其他（含平台单列的包装/礼品服务费） | 已计入 A 的包材采购成本不得再以 `fee_type=6` 重复；`fee_type=4` 与 `cost_type=7 include_in_landed=1` 由 `cost.warehouse.includeInLanded` 单开关互斥（§6.7.2） |

路由判定顺序（写入与对账共用）：

1. 是**买家支付的价外加收**且非商品价内 → B（`allocated_fee`，收入）；
2. 是**平台/支付/物流/广告/仓储账单**上的费用 → C（`order_order_fee`）；
3. 是**我方采购/生产/跨境物流/包材**等可按 SKU 版本化的成本 → A（`product_sku_cost`）；
4. 三者都不满足的成本性支出 → 不允许进订单行/费用表，暂记人工费用台账（四期补表），禁止用 `allocated_fee` 负数或 `fee_type=6` 兜底造成口径污染。

> 对账作业（三期）按订单比对：`order_order.pay_amount`（买家实付）− `Σ order_order_fee.settle_amount`（平台费用）− `Σ item.unit_landed_cost × qty`（成本）− 价内税拆分，结果应与订单净利汇总一致；同一 `source + charge_time + amount` 的费用行重复导入按幂等键去重（§6.7.1）。

### 6.8 已知缺口（v2.2 显式标注）

| 缺口 | 影响 | 处置 |
|---|---|---|
| **退货回流**：退货入库、质检分级、二次上架、库存回补、退款冲减成本的完整闭环未设计 | 售后成本核算与库存准确性 | 排入**四期**；本版仅定义 `order_after_sale`（补发/换货/退货退款登记）与 `refund_amount`，退货仓内作业不建表。风险见 R-11 |
| 仓库与库存（WMS） | `warehouse_ref` 仅为外置引用；多仓分配、可用量、占用/释放未落到本方案 | 依赖后续 wms 模块；本方案只定义契约边界（`InventoryApi` 未实现） |
| 店铺平台授权凭证 | 抓单/刊登 API 凭证未建模 | 二期随抓单对接补 `shop_platform_auth` |
| 广告/促销费用精细归因 | 仅按订单或按月分摊 | 三期 `order_order_fee(fee_type=5)` 先做粗粒度 |

---

## 7. 多租户、数据权限与删除语义

### 7.1 租户口径（D1 / D2）

`cbe.tenant.enable=true`。框架行为（`TenantDatabaseInterceptor.computeIgnoreTable`）：

- DO 继承 `TenantBaseDO` → **参与**租户过滤，表必须有 `tenant_id` 列；
- DO 加 `@TenantIgnore` → 忽略租户过滤；
- 其余 → 仍**参与**租户过滤（`tenant_id` 列缺失即 SQL 报错）。

因此每张新表必须显式二选一，无"默认安全"路径：

| 表 | 隔离方式 | DO 基类 | 说明 |
|---|---|---|---|
| `product_*`（除下述平台级） | 租户内 | `TenantBaseDO` | 产品库按租户隔离（D1 默认） |
| `shop_*`、`order_*` | 租户内 | `TenantBaseDO` | 与店铺同租户（D2 默认：租户 ⊃ 多店铺） |
| 未来 HS 编码字典 / 证书类型字典 / 国家地区 | **平台级共享** | `BaseDO` + `@TenantIgnore` | DDL 注释必须标 `[平台级]` |

租户 + 店铺两层（D2 默认）：`tenant_id` 用于数据隔离，`shop_id` 用于业务归属；数据权限可再按 `shop_id` 收一层（可选扩展）。

### 7.2 数据权限注册（技术 P0-2）

锚点字段统一为 `dept_id` + `owner_user_id`（`product_template` / `product_variant` / `product_sku` / `shop_channel_listing` / `shop_channel_sku` / `order_order`）。

```java
@Configuration
public class ProductDataPermissionConfiguration {

    @Bean
    public DeptDataPermissionRuleCustomizer productDataPermissionRuleCustomizer() {
        return rule -> {
            rule.addDeptColumn(TemplateDO.class, "dept_id");
            rule.addUserColumn(TemplateDO.class, "owner_user_id");
            rule.addDeptColumn(SkuDO.class, "dept_id");
            rule.addUserColumn(SkuDO.class, "owner_user_id");
            rule.addUserColumn(ChannelListingDO.class, "owner_user_id");
        };
    }
}
```

配套约定：

- 抓单解析、事件消费、定时任务等内部链路必须 `@DataPermission(enable = false)`，否则会因无登录用户被过滤为空。
- 数据权限只对"列表/分页/导出"生效，RPC 内部调用走 `@DataPermission(enable = false)` + 显式 `tenantId` 参数。
- 反向校验：`ResourceDataPermissionRule` 已在本仓库存在（`user_role` 资源授权），产品域若接入按资源授权，需在 `ColumnBind` 里登记可授权列白名单。

### 7.3 逻辑删除与 `effective_to` 的语义边界（技术 P1-2，I-6）

表分三族，**语义不得混用**（v2.2 新增第三族，修 S-1）：

| 族 | 成员 | 删除语义 | `deleted` | delete 接口 |
|---|---|---|---|---|
| **主数据族** | `product_template` / `product_variant` / `product_sku` / `product_category` / `product_brand` / `product_sku_image` / `shop_info` | 逻辑删除（`@TableLogic`） | 0/1 | 提供 |
| **区间/流水族** | `shop_channel_listing` / `shop_channel_sku` / `shop_channel_sku_price` / `product_sku_cost` / `product_sku_source` / `product_sku_bundle` / `product_sku_compliance` / `order_*` | **只增不改不删**，失效靠 `effective_to` / `status` | 恒 0 | **不提供** |
| **覆盖族**（v2.2 新增） | `product_sku_i18n` / `product_attr_value_i18n` / `product_sku_customs` / `product_variant_attr` / `product_size_mapping` / `product_template_attr_def` / `product_market_country` | **覆盖更新（upsert），不删不重建**：`(owner, key)` 唯一，改值即 UPDATE；需要"停用"时用 `status` | 恒 0 | **不提供** |

关键取舍（与 yudao 惯例的差异，需在评审时明确）：

- 主数据族 UK **不含 `deleted`**（yudao 的 `uk(code, deleted)` 只能容忍一条已删记录，第二次删除即唯一键冲突）。不带 `deleted` 的代价是"逻辑删除后编码永久占用"——这恰好是 `sku_code` 永不复用（I-12）的物理保障，属预期行为。
- 区间族不继承 `@TableLogic` 语义的 delete 用法：DO 仍继承 `BaseDO`（获得审计列），但 Service 不暴露 `removeById`，且 DDL 的 UK 不含 `deleted`。
- **覆盖族是 v2.2 对"逻辑删除与 UK 冲突"的正式回应**：`product_sku_i18n`（UK `sku_id+lang`）、`product_sku_customs`（UK `sku_id+dest_country`）、`product_variant_attr`（UK `variant_id+attr_key`）、`product_attr_value_i18n`（UK `attr_value_id+lang`）、`product_size_mapping`（UK `size_group+system+label`）这五张表的唯一键就是业务主键，一旦逻辑删除就无法再插入同一组合。因此：

  | 旧做法（v2.1） | 新做法（v2.2） |
  |---|---|
  | `@TableLogic` + delete 接口 | **不提供 delete**；改语言即 UPDATE 该行；删语言无业务意义，直接不展示 |
  | 关务改 `dest_country` 口径 | UPDATE 该行（`(sku_id, dest_country)` 覆盖） |
  | 变体换属性值 | 由 `VariantService.saveAttrs()` **整体覆盖**（差集 UPDATE/INSERT）后重算 `attrs_hash` |
  | 属性值字典下线 | `product_attr_value.status=1 停用`（**新增列**），不删行 |

- 反射单测断言：覆盖族对应 DO **不得出现 `removeById` 调用**，且对应 Controller 无 `delete` 映射。

### 7.4 主键与编码规则

| 项 | 规则 |
|---|---|
| 主键 | `BIGINT AUTO_INCREMENT`；DO 加 `@TableId`，`@KeySequence` 仅为多数据库兼容（MySQL 可省） |
| 业务编码 | `template_code` / `variant_code` / `sku_code` / `shop_code` 由业务规则生成，写入后不可改、不可复用 |
| 组合装编码 | 独立 `sku_code`，不派生自成分（避免成分变更时编码语义漂移） |
| 外部编码 | `supplier_code`、`msku` 等外置编码以字符串存储，不建外键、不做外键约束 |

### 7.5 批量写与并发

- 单行更新：`@Version` 乐观锁（已启用）。
- 批量改价/批量改状态：逐行乐观锁会大量失败重试，改用 `SELECT ... FOR UPDATE`（`ForUpdateInnerInterceptor`）+ 每批 200 行提交。
- 区间切换（改绑/换供应商/换价）：`UPDATE 旧行 SET effective_to = ?` 与 `INSERT 新行` 必须同事务，并依赖 UK 兜底并发（第二条 INSERT 会因 `uk(..._open)` 失败，由 Service 重试一次）。

---

## 8. DDL 草案

### 8.1 公共约定

- 字符集 `utf8mb4` / 排序 `utf8mb4_general_ci`（与 yudao 现有脚本一致），引擎 `InnoDB`。
- 每张表固定包含：`tenant_id BIGINT NOT NULL DEFAULT 0`（平台级表除外）+ 审计列 `creator / create_time / updater / update_time / deleted`。
- 区间表范式：`effective_from DATETIME(3) NOT NULL` + `effective_to DATETIME(3) NOT NULL DEFAULT '9999-12-31 23:59:59.000'` + `UNIQUE (owner..., effective_to)`。
- 金额 `DECIMAL(18,6)`，汇率 `DECIMAL(18,8)`，尺寸 `DECIMAL(10,2)`，时间统一 `DATETIME(3)`。
- 统一以 `tenant_id` 打头的唯一键（I-8）。
- 脚本落位：`sql/mysql/cbe-product.sql`、`cbe-shop.sql`、`cbe-order.sql`、`cbe-dict.sql`、`cbe-menu.sql`（仓库当前无 `sql/` 目录，需新建）。

### 8.2 product 域（一期）

```sql
-- ============ 1. 分类 ============
CREATE TABLE product_category (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id   BIGINT       NOT NULL DEFAULT 0,
  parent_id   BIGINT       NOT NULL DEFAULT 0,
  code        VARCHAR(64)  NOT NULL,
  name        VARCHAR(128) NOT NULL,
  path        VARCHAR(512) NOT NULL DEFAULT '' COMMENT '祖先路径，如 0,1,3',
  level       TINYINT      NOT NULL DEFAULT 1,
  sort        INT          NOT NULL DEFAULT 0,
  status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0 开启 1 关闭',
  creator     VARCHAR(64)  NOT NULL DEFAULT '',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater     VARCHAR(64)  NOT NULL DEFAULT '',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_code (tenant_id, code),
  KEY idx_parent (tenant_id, parent_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='产品分类';

-- ============ 2. 品牌 ============
CREATE TABLE product_brand (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id    BIGINT       NOT NULL DEFAULT 0,
  code         VARCHAR(64)  NOT NULL,
  name         VARCHAR(128) NOT NULL,
  country_code CHAR(2)      DEFAULT NULL,
  sort         INT          NOT NULL DEFAULT 0,
  status       TINYINT      NOT NULL DEFAULT 0,
  creator      VARCHAR(64)  NOT NULL DEFAULT '',
  create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater      VARCHAR(64)  NOT NULL DEFAULT '',
  update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted      BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_code (tenant_id, code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='品牌';

-- ============ 2.1 市场 ↔ 国家映射【平台级】 ============
CREATE TABLE product_market_country (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  market_code  VARCHAR(16) NOT NULL COMMENT 'EU/US/JP/UK/AU',
  country_code CHAR(2)     NOT NULL COMMENT 'ISO-3166-1 alpha-2',
  is_default   TINYINT     NOT NULL DEFAULT 0,
  sort         INT         NOT NULL DEFAULT 0,
  creator      VARCHAR(64) NOT NULL DEFAULT '',
  create_time  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater      VARCHAR(64) NOT NULL DEFAULT '',
  update_time  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted      BIT(1)      NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_market_country (market_code, country_code),
  KEY idx_country (country_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='[平台级] 市场与国家映射（@TenantIgnore）';

-- ============ 3. L1 款式模板 ============
CREATE TABLE product_template (
  id               BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id        BIGINT       NOT NULL DEFAULT 0,
  template_code    VARCHAR(64)  NOT NULL COMMENT '款式编码，永不复用',
  template_name    VARCHAR(255) NOT NULL,
  main_sku         VARCHAR(64)  DEFAULT NULL COMMENT '展示用主 SKU，非可售单位',
  category_id      BIGINT       NOT NULL DEFAULT 0,
  brand_id         BIGINT       NOT NULL DEFAULT 0,
  declare_name     VARCHAR(255) DEFAULT NULL COMMENT '默认申报英文品名',
  hs_code          VARCHAR(16)  DEFAULT NULL COMMENT '默认 HS，SKU 可覆盖',
  sds_code         VARCHAR(64)  DEFAULT NULL,
  lifecycle_status TINYINT      NOT NULL DEFAULT 0 COMMENT '字典 product_template_lifecycle',
  owner_user_id    BIGINT       NOT NULL DEFAULT 0,
  dept_id          BIGINT       NOT NULL DEFAULT 0,
  version          INT          NOT NULL DEFAULT 0,
  creator          VARCHAR(64)  NOT NULL DEFAULT '',
  create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater          VARCHAR(64)  NOT NULL DEFAULT '',
  update_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted          BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_template_code (tenant_id, template_code),
  KEY idx_category (tenant_id, category_id),
  KEY idx_owner (tenant_id, dept_id, owner_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='L1 款式模板（内部父体，不可售）';

-- ============ 4. 变体维度定义 ============
CREATE TABLE product_template_attr_def (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id     BIGINT       NOT NULL DEFAULT 0,
  template_id   BIGINT       NOT NULL,
  attr_key      VARCHAR(64)  NOT NULL COMMENT 'color/size/craft',
  attr_name     VARCHAR(128) NOT NULL,
  attr_type     TINYINT      NOT NULL DEFAULT 1 COMMENT '1 枚举 2 文本 3 数值 4 日期',
  is_variant    TINYINT      NOT NULL DEFAULT 1 COMMENT '1 参与变体维度 2 仅描述',
  is_size       TINYINT      NOT NULL DEFAULT 0 COMMENT '1 尺码维度',
  size_group_id BIGINT       DEFAULT NULL,
  required      TINYINT      NOT NULL DEFAULT 0,
  sort          INT          NOT NULL DEFAULT 0,
  creator       VARCHAR(64)  NOT NULL DEFAULT '',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater       VARCHAR(64)  NOT NULL DEFAULT '',
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_template_key (tenant_id, template_id, attr_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='变体维度定义';

-- ============ 5. 属性可选值 + i18n ============
CREATE TABLE product_attr_value (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id       BIGINT       NOT NULL DEFAULT 0,
  attr_key        VARCHAR(64)  NOT NULL,
  value_code      VARCHAR(64)  NOT NULL,
  canonical_value VARCHAR(128) NOT NULL COMMENT '内部规范值',
  sort            INT          NOT NULL DEFAULT 0,
  status          TINYINT      NOT NULL DEFAULT 0 COMMENT '0 启用 1 停用（下线用停用，不删除）',
  creator         VARCHAR(64)  NOT NULL DEFAULT '',
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater         VARCHAR(64)  NOT NULL DEFAULT '',
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_key_value (tenant_id, attr_key, value_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='属性值字典';

CREATE TABLE product_attr_value_i18n (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id     BIGINT       NOT NULL DEFAULT 0,
  attr_value_id BIGINT       NOT NULL,
  lang          VARCHAR(10)  NOT NULL COMMENT 'BCP-47，如 en-US',
  display_value VARCHAR(255) NOT NULL,
  creator       VARCHAR(64)  NOT NULL DEFAULT '',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater       VARCHAR(64)  NOT NULL DEFAULT '',
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_value_lang (attr_value_id, lang)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='属性值多语言';

-- ============ 6. 尺码组 + 体系映射 ============
CREATE TABLE product_size_group (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id   BIGINT       NOT NULL DEFAULT 0,
  code        VARCHAR(64)  NOT NULL,
  name        VARCHAR(128) NOT NULL,
  creator     VARCHAR(64)  NOT NULL DEFAULT '',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater     VARCHAR(64)  NOT NULL DEFAULT '',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_code (tenant_id, code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='尺码组';

CREATE TABLE product_size_mapping (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id       BIGINT       NOT NULL DEFAULT 0,
  size_group_id   BIGINT       NOT NULL,
  size_system     VARCHAR(16)  NOT NULL COMMENT 'US/EU/UK/JP/CN/universal',
  size_label      VARCHAR(32)  NOT NULL COMMENT '展示标签，如 M / 38 / 9.5',
  canonical_value VARCHAR(128) NOT NULL COMMENT '对应 variant_attr.attr_value',
  sort            INT          NOT NULL DEFAULT 0,
  creator         VARCHAR(64)  NOT NULL DEFAULT '',
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater         VARCHAR(64)  NOT NULL DEFAULT '',
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_group_system_label (size_group_id, size_system, size_label),
  KEY idx_canonical (tenant_id, size_group_id, canonical_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='尺码体系映射';

-- ============ 7. L2 变体 ============
CREATE TABLE product_variant (
  id               BIGINT      NOT NULL AUTO_INCREMENT,
  tenant_id        BIGINT      NOT NULL DEFAULT 0,
  template_id      BIGINT      NOT NULL,
  variant_code     VARCHAR(64) NOT NULL COMMENT '永不复用',
  attrs_hash       CHAR(64)    NOT NULL COMMENT 'attr_key 升序拼接后 SHA-256',
  lifecycle_status TINYINT     NOT NULL DEFAULT 0 COMMENT '字典 product_variant_lifecycle',
  version          INT         NOT NULL DEFAULT 0,
  creator          VARCHAR(64) NOT NULL DEFAULT '',
  create_time      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater          VARCHAR(64) NOT NULL DEFAULT '',
  update_time      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted          BIT(1)      NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_variant_code (tenant_id, variant_code),
  UNIQUE KEY uk_template_attrs (tenant_id, template_id, attrs_hash),
  KEY idx_template (tenant_id, template_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='L2 变体（内部子体，不可售）';

CREATE TABLE product_variant_attr (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id   BIGINT       NOT NULL DEFAULT 0,
  variant_id  BIGINT       NOT NULL,
  attr_key    VARCHAR(64)  NOT NULL,
  attr_value  VARCHAR(128) NOT NULL COMMENT '内部规范值',
  value_num   DECIMAL(18,4) DEFAULT NULL COMMENT '数值冗余，供区间筛选',
  value_date  DATE         DEFAULT NULL,
  creator     VARCHAR(64)  NOT NULL DEFAULT '',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater     VARCHAR(64)  NOT NULL DEFAULT '',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_variant_key (variant_id, attr_key),
  KEY idx_key_value (tenant_id, attr_key, attr_value),
  KEY idx_key_num (tenant_id, attr_key, value_num)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='变体属性（EAV，可筛选）';

-- ============ 8. L3 交易实例 ============
CREATE TABLE product_sku (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'productId',
  tenant_id        BIGINT        NOT NULL DEFAULT 0,
  variant_id       BIGINT        DEFAULT NULL COMMENT '组合装为空',
  sku_code         VARCHAR(64)   NOT NULL COMMENT '全局唯一、永不复用',
  sku_name         VARCHAR(255)  NOT NULL COMMENT '内部/中文名，多语言见 i18n',
  sku_type         TINYINT       NOT NULL DEFAULT 1 COMMENT '1 备货 2 按单生产 3 组合装',
  fulfillment_mode TINYINT       NOT NULL DEFAULT 2 COMMENT '1 FBA 2 FBM 3 3PL 4 POD 5 预售',
  stock_mode       TINYINT       NOT NULL DEFAULT 1 COMMENT '1 实物库存 2 成分推导（组合装固定 2）',
  customs_mode     TINYINT       NOT NULL DEFAULT 2 COMMENT '1 按成分申报 2 整体申报；默认 2（v2.3 N-3），非组合装固定 2，组合装创建时显式置 1',
  purchase_type    TINYINT       NOT NULL DEFAULT 1 COMMENT '字典 product_purchase_type',
  weight_g         INT           DEFAULT NULL,
  length_mm        DECIMAL(10,2) DEFAULT NULL,
  width_mm         DECIMAL(10,2) DEFAULT NULL,
  height_mm        DECIMAL(10,2) DEFAULT NULL,
  volume_mm3       BIGINT GENERATED ALWAYS AS (ROUND(length_mm * width_mm * height_mm)) STORED,
  standard_cost    DECIMAL(18,6) DEFAULT NULL COMMENT '采购成本基准，明细见 product_sku_cost',
  cost_currency    CHAR(3)       NOT NULL DEFAULT 'CNY',
  drafting_status  TINYINT       NOT NULL DEFAULT 0,
  compliance_status TINYINT      NOT NULL DEFAULT 2 COMMENT '汇总（字典 product_sku_compliance_status）：0 合规 1 不合规 2 未上架；一期无 L4 恒 2（v2.3 N-7）',
  lifecycle_status TINYINT       NOT NULL DEFAULT 0 COMMENT '字典 product_sku_lifecycle（内部，非刊登）',
  presale_days     SMALLINT      DEFAULT NULL COMMENT 'fulfillment_mode=5 必填',
  owner_user_id    BIGINT        NOT NULL DEFAULT 0,
  dept_id          BIGINT        NOT NULL DEFAULT 0,
  version          INT           NOT NULL DEFAULT 0,
  creator          VARCHAR(64)   NOT NULL DEFAULT '',
  create_time      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater          VARCHAR(64)   NOT NULL DEFAULT '',
  update_time      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted          BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_sku_code (tenant_id, sku_code),
  KEY idx_variant (tenant_id, variant_id),
  KEY idx_status (tenant_id, lifecycle_status, sku_type),
  KEY idx_owner (tenant_id, dept_id, owner_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='L3 交易实例：唯一履约单位';

-- ============ 9. 多语言 / 图片 ============
CREATE TABLE product_sku_i18n (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id   BIGINT       NOT NULL DEFAULT 0,
  sku_id      BIGINT       NOT NULL,
  lang        VARCHAR(10)  NOT NULL,
  sku_name    VARCHAR(255) NOT NULL,
  sub_title   VARCHAR(255) DEFAULT NULL,
  description TEXT         DEFAULT NULL,
  keywords    VARCHAR(512) DEFAULT NULL,
  creator     VARCHAR(64)  NOT NULL DEFAULT '',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater     VARCHAR(64)  NOT NULL DEFAULT '',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sku_lang (sku_id, lang)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU 多语言';

CREATE TABLE product_sku_image (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id   BIGINT       NOT NULL DEFAULT 0,
  sku_id      BIGINT       NOT NULL,
  url         VARCHAR(512) NOT NULL,
  file_id     BIGINT       DEFAULT NULL COMMENT 'infra_file.id',
  image_type  TINYINT      NOT NULL DEFAULT 1 COMMENT '1 主图 2 附图 3 详情',
  sort        INT          NOT NULL DEFAULT 0,
  creator     VARCHAR(64)  NOT NULL DEFAULT '',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater     VARCHAR(64)  NOT NULL DEFAULT '',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  KEY idx_sku (sku_id, sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU 图片';

-- ============ 10. 成本（区间表） ============
CREATE TABLE product_sku_cost (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT        NOT NULL DEFAULT 0,
  sku_id         BIGINT        NOT NULL,
  cost_type      TINYINT       NOT NULL COMMENT '1 采购 2 头程 3 关税 4 包材 5 组装 6 其他 7 仓储',
  include_in_landed TINYINT    NOT NULL DEFAULT 1 COMMENT '1 计入落地成本；7 仓储默认 0（期间费用）',
  amount         DECIMAL(18,6) NOT NULL,
  currency       CHAR(3)       NOT NULL DEFAULT 'CNY',
  source_type    TINYINT       NOT NULL DEFAULT 1 COMMENT '1 手工 2 采购单 3 分摊',
  source_id      BIGINT        DEFAULT NULL,
  effective_from DATETIME(3)   NOT NULL,
  effective_to   DATETIME(3)   NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  version        INT           NOT NULL DEFAULT 0,
  creator        VARCHAR(64)   NOT NULL DEFAULT '',
  create_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)   NOT NULL DEFAULT '',
  update_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)        NOT NULL DEFAULT b'0' COMMENT '区间表恒为 0，不提供删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sku_type_open (sku_id, cost_type, effective_to),
  KEY idx_sku_from (sku_id, cost_type, effective_from)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成本版本表（落地成本来源）';

-- ============ 11. 货源（区间表） ============
CREATE TABLE product_sku_source (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT        NOT NULL DEFAULT 0,
  sku_id         BIGINT        NOT NULL,
  supplier_code  VARCHAR(64)   NOT NULL COMMENT '外置供应商编码',
  supplier_sku   VARCHAR(64)   DEFAULT NULL,
  purchase_price DECIMAL(18,6) DEFAULT NULL,
  currency       CHAR(3)       NOT NULL DEFAULT 'CNY',
  priority       TINYINT       NOT NULL DEFAULT 1 COMMENT '1 主供 2 备供',
  lead_time_days INT           DEFAULT NULL,
  effective_from DATETIME(3)   NOT NULL,
  effective_to   DATETIME(3)   NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  creator        VARCHAR(64)   NOT NULL DEFAULT '',
  create_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)   NOT NULL DEFAULT '',
  update_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sku_supplier_open (sku_id, supplier_code, effective_to),
  KEY idx_sku (tenant_id, sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU 货源（主/备 + 区间）';

-- ============ 12. 关务 ============
CREATE TABLE product_sku_customs (
  id                 BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id          BIGINT        NOT NULL DEFAULT 0,
  sku_id             BIGINT        NOT NULL,
  dest_country       CHAR(2)       NOT NULL DEFAULT '*' COMMENT '*=默认口径',
  origin_country     CHAR(2)       NOT NULL,
  hs_code            VARCHAR(16)   NOT NULL,
  declare_name       VARCHAR(255)  NOT NULL COMMENT '申报英文品名',
  declare_name_local VARCHAR(255)  DEFAULT NULL,
  declare_price      DECIMAL(18,6) NOT NULL,
  declare_currency   CHAR(3)       NOT NULL,
  material           VARCHAR(255)  DEFAULT NULL,
  usage_desc         VARCHAR(255)  DEFAULT NULL,
  legal_unit         VARCHAR(16)   DEFAULT NULL COMMENT 'PCS/KG/M',
  legal_unit_qty     DECIMAL(18,4) NOT NULL DEFAULT 1,
  is_battery         TINYINT       NOT NULL DEFAULT 0,
  battery_type       VARCHAR(32)   DEFAULT NULL,
  is_dangerous       TINYINT       NOT NULL DEFAULT 0,
  un_no              VARCHAR(16)   DEFAULT NULL,
  license_required   TINYINT       NOT NULL DEFAULT 0,
  creator            VARCHAR(64)   NOT NULL DEFAULT '',
  create_time        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater            VARCHAR(64)   NOT NULL DEFAULT '',
  update_time        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted            BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sku_country (sku_id, dest_country)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SKU 关务要素（默认 + 国家覆盖）';

-- ============ 13. 合规（分市场，有效期） ============
CREATE TABLE product_sku_compliance (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id   BIGINT       NOT NULL DEFAULT 0,
  sku_id      BIGINT       NOT NULL,
  market      VARCHAR(16)  NOT NULL COMMENT 'US/JP/EU/UK',
  cert_type   VARCHAR(32)  NOT NULL COMMENT 'CE/FCC/PSE/CPC/MSDS',
  status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0 待提交 1 已提交 2 生效 3 过期 4 拒绝',
  cert_no     VARCHAR(128) DEFAULT NULL,
  valid_from  DATETIME(3)  NOT NULL,
  valid_to    DATETIME(3)  NOT NULL,
  file_url    VARCHAR(512) DEFAULT NULL,
  creator     VARCHAR(64)  NOT NULL DEFAULT '',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater     VARCHAR(64)  NOT NULL DEFAULT '',
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sku_market_cert_from (sku_id, market, cert_type, valid_from),
  KEY idx_sku_market (tenant_id, sku_id, market),
  KEY idx_expire (tenant_id, status, valid_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分市场合规资质（区间不重叠由应用校验）';

-- ============ 14. 组合装 BOM（区间表） ============
CREATE TABLE product_sku_bundle (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  tenant_id       BIGINT      NOT NULL DEFAULT 0,
  bundle_sku_id   BIGINT      NOT NULL COMMENT 'sku_type=3',
  component_sku_id BIGINT     NOT NULL,
  qty             INT         NOT NULL,
  sort            INT         NOT NULL DEFAULT 0,
  bom_version     INT         NOT NULL DEFAULT 1,
  customs_mode    TINYINT     NOT NULL DEFAULT 1 COMMENT '1 按成分分别申报 2 整体申报',
  effective_from  DATETIME(3) NOT NULL,
  effective_to    DATETIME(3) NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  creator         VARCHAR(64) NOT NULL DEFAULT '',
  create_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater         VARCHAR(64) NOT NULL DEFAULT '',
  update_time     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         BIT(1)      NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_bundle_comp_open (bundle_sku_id, component_sku_id, effective_to),
  KEY idx_component (component_sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='组合装 BOM（不持有独立库存）';

-- ============ 15. 事件 outbox ============
CREATE TABLE product_event_outbox (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT       NOT NULL DEFAULT 0,
  event_id       VARCHAR(64)  NOT NULL COMMENT 'UUID，消费端幂等键',
  event_type     VARCHAR(64)  NOT NULL,
  aggregate_type VARCHAR(32)  NOT NULL COMMENT 'SKU/VARIANT/TEMPLATE/BOM',
  aggregate_id   BIGINT       NOT NULL,
  version        INT          NOT NULL DEFAULT 0,
  changed_fields VARCHAR(512) NOT NULL DEFAULT '',
  payload        JSON         NOT NULL,
  status         TINYINT      NOT NULL DEFAULT 0 COMMENT '0 待投递 1 已投递 2 失败',
  retry_count    INT          NOT NULL DEFAULT 0,
  next_retry_time DATETIME    DEFAULT NULL,
  creator        VARCHAR(64)  NOT NULL DEFAULT '',
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)  NOT NULL DEFAULT '',
  update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_event (aggregate_type, aggregate_id, event_type, version),
  KEY idx_status_retry (status, next_retry_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='领域事件 outbox（本地消息表）';
```

### 8.3 shop 域（二期）

```sql
-- ============ 16. 店铺 ============
CREATE TABLE shop_info (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id       BIGINT       NOT NULL DEFAULT 0,
  shop_code       VARCHAR(64)  NOT NULL,
  shop_name       VARCHAR(128) NOT NULL,
  platform        VARCHAR(32)  NOT NULL COMMENT 'amazon/shopify/tiktok',
  marketplace     VARCHAR(16)  NOT NULL DEFAULT '' COMMENT 'US/JP/DE',
  country_code    CHAR(2)      DEFAULT NULL,
  currency        CHAR(3)      NOT NULL DEFAULT 'USD' COMMENT '平台结算币种',
  settle_currency CHAR(3)      NOT NULL DEFAULT 'CNY' COMMENT '我方记账币种',
  timezone        VARCHAR(64)  NOT NULL DEFAULT 'UTC',
  status          TINYINT      NOT NULL DEFAULT 0,
  owner_user_id   BIGINT       NOT NULL DEFAULT 0,
  dept_id         BIGINT       NOT NULL DEFAULT 0,
  creator         VARCHAR(64)  NOT NULL DEFAULT '',
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater         VARCHAR(64)  NOT NULL DEFAULT '',
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tenant_shop_code (tenant_id, shop_code),
  KEY idx_platform (tenant_id, platform, marketplace)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='店铺';

-- ============ 17. 平台父体 / 变体系列 ============
CREATE TABLE shop_channel_listing (
  id                    BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id             BIGINT       NOT NULL DEFAULT 0,
  shop_id               BIGINT       NOT NULL,
  platform              VARCHAR(32)  NOT NULL,
  marketplace           VARCHAR(16)  NOT NULL DEFAULT '',
  parent_sku            VARCHAR(64)  NOT NULL,
  parent_asin           VARCHAR(32)  DEFAULT NULL,
  variation_theme       VARCHAR(64)  DEFAULT NULL COMMENT '平台创建后不可改',
  non_varying_snapshot  JSON         DEFAULT NULL COMMENT '本层自有配置，非主数据',
  status                TINYINT      NOT NULL DEFAULT 0 COMMENT '字典 shop_listing_status',
  owner_user_id         BIGINT       NOT NULL DEFAULT 0,
  effective_from        DATETIME(3)  NOT NULL,
  effective_to          DATETIME(3)  NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  creator               VARCHAR(64)  NOT NULL DEFAULT '',
  create_time           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater               VARCHAR(64)  NOT NULL DEFAULT '',
  update_time           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted               BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_shop_parent_open (shop_id, parent_sku, effective_to),
  KEY idx_parent_asin (shop_id, platform, marketplace, parent_asin)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='L4 平台父体（不可售容器）';

-- ============ 18. 渠道子体映射（修正 v1 键错误） ============
CREATE TABLE shop_channel_sku (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT      NOT NULL DEFAULT 0,
  listing_id     BIGINT      NOT NULL,
  shop_id        BIGINT      NOT NULL COMMENT '冗余：解析热路径',
  platform       VARCHAR(32) NOT NULL COMMENT '冗余',
  marketplace    VARCHAR(16) NOT NULL DEFAULT '' COMMENT '冗余',
  product_id     BIGINT      NOT NULL COMMENT 'L3 productId',
  seller_sku     VARCHAR(64) NOT NULL COMMENT 'MSKU',
  child_asin     VARCHAR(32) DEFAULT NULL,
  fnsku          VARCHAR(32) DEFAULT NULL,
  fulfillment_mode TINYINT   NOT NULL DEFAULT 2 COMMENT '实际履约模式：1 FBA 2 FBM 3 3PL 4 POD 5 预售',
  status         TINYINT     NOT NULL DEFAULT 0 COMMENT '刊登状态，不回灌 L3',
  effective_from DATETIME(3) NOT NULL,
  effective_to   DATETIME(3) NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  creator        VARCHAR(64) NOT NULL DEFAULT '',
  create_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64) NOT NULL DEFAULT '',
  update_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)      NOT NULL DEFAULT b'0' COMMENT '仅增不删，恒 0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_shop_sku_open (shop_id, seller_sku, effective_to),
  KEY idx_shop_sku_from (shop_id, seller_sku, effective_from),
  KEY idx_shop_asin (shop_id, platform, marketplace, child_asin),
  KEY idx_product (tenant_id, product_id),
  KEY idx_listing (listing_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='L4 渠道子体 ↔ L3 映射（区间表）';

-- ============ 19. 渠道价目（区间表；v2.3 改键修 N-6/D9） ============
CREATE TABLE shop_channel_sku_price (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT        NOT NULL DEFAULT 0,
  shop_id        BIGINT        NOT NULL,
  seller_sku     VARCHAR(64)   NOT NULL COMMENT 'MSKU 业务键：与模式区间解耦，切履约模式不换键',
  marketplace    VARCHAR(16)   NOT NULL DEFAULT '',
  currency       CHAR(3)       NOT NULL,
  list_price     DECIMAL(18,6) NOT NULL,
  sale_price     DECIMAL(18,6) DEFAULT NULL,
  min_price      DECIMAL(18,6) DEFAULT NULL,
  tax_inclusive  TINYINT       NOT NULL DEFAULT 0 COMMENT '0 价外税(US/CA) 1 价内税(EU/JP)',
  tax_rate       DECIMAL(8,4)  DEFAULT NULL,
  effective_from DATETIME(3)   NOT NULL,
  effective_to   DATETIME(3)   NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  creator        VARCHAR(64)   NOT NULL DEFAULT '',
  create_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)   NOT NULL DEFAULT '',
  update_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_shop_sku_ccy_open (tenant_id, shop_id, seller_sku, currency, effective_to),
  KEY idx_lookup (shop_id, marketplace, currency, effective_from)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='渠道价目（多市场多币种；独立于履约模式区间的时间轴）';

-- ============ 20. 汇率 ============
CREATE TABLE shop_fx_rate (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT        NOT NULL DEFAULT 0,
  from_currency  CHAR(3)       NOT NULL,
  to_currency    CHAR(3)       NOT NULL,
  rate           DECIMAL(18,8) NOT NULL,
  rate_type      TINYINT       NOT NULL DEFAULT 1 COMMENT '1 平台结算 2 银行 3 手工',
  effective_date DATE          NOT NULL,
  creator        VARCHAR(64)   NOT NULL DEFAULT '',
  create_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)   NOT NULL DEFAULT '',
  update_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_pair_date_type (tenant_id, from_currency, to_currency, rate_type, effective_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='汇率（按日）';
```

### 8.4 order 域（三期）

```sql
-- ============ 21. 父订单 ============
CREATE TABLE order_order (
  id                BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id         BIGINT        NOT NULL DEFAULT 0,
  shop_id           BIGINT        NOT NULL,
  platform_order_no VARCHAR(64)   NOT NULL,
  order_lang        VARCHAR(10)   NOT NULL DEFAULT 'en-US' COMMENT '下单语言（快照）',
  currency          CHAR(3)       NOT NULL,
  fx_rate           DECIMAL(18,8) NOT NULL DEFAULT 1,
  settle_currency   CHAR(3)       NOT NULL DEFAULT 'CNY',
  goods_amount      DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '商品总额',
  discount_amount   DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '订单级优惠总额',
  shipping_amount   DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '运费总额',
  pay_amount        DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '买家含税实付总额（I-14，v2.3 N-5 统一命名）',
  settle_amount     DECIMAL(18,6) NOT NULL DEFAULT 0,
  tax_amount        DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '价外税=外加税额；价内税=内含税额拆分(memo)',
  tax_inclusive     TINYINT       NOT NULL DEFAULT 0 COMMENT '0 价外税(US/CA) 1 价内税(EU/JP)，v2.3 N-4',
  refunded_amount   DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '累计退款',
  commission_amount DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '平台佣金汇总（费用表聚合）',
  fulfillment_fee_amount DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '履约配送费汇总',
  payment_fee_amount     DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '支付手续费汇总',
  other_fee_amount       DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '其他费用汇总',
  buyer_country     CHAR(2)       DEFAULT NULL,
  pay_time          DATETIME(3)   DEFAULT NULL,
  ship_deadline     DATETIME(3)   DEFAULT NULL,
  presale           TINYINT       NOT NULL DEFAULT 0,
  status            TINYINT       NOT NULL DEFAULT 0 COMMENT '字典 order_status',
  creator           VARCHAR(64)   NOT NULL DEFAULT '',
  create_time       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater           VARCHAR(64)   NOT NULL DEFAULT '',
  update_time       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted           BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_shop_order (shop_id, platform_order_no),
  KEY idx_status (tenant_id, status, pay_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='父订单';

-- ============ 22. 订单行（快照 + 汇率 + 落地成本） ============
CREATE TABLE order_order_item (
  id                BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id         BIGINT        NOT NULL DEFAULT 0,
  order_id          BIGINT        NOT NULL,
  sub_order_id      BIGINT        DEFAULT NULL COMMENT '拆分后回填',
  product_id        BIGINT        NOT NULL COMMENT 'L3 productId，唯一履约引用',
  seller_sku        VARCHAR(64)   NOT NULL COMMENT '下单时渠道标识（回溯用）',
  channel_sku_id    BIGINT        DEFAULT NULL,
  qty               INT           NOT NULL,
  unit_price        DECIMAL(18,6) NOT NULL,
  goods_amount      DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT 'unit_price × qty',
  discount_amount   DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '分摊到行的优惠',
  shipping_amount   DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '分摊到行的运费',
  allocated_fee     DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '收入侧价外附加分摊（白名单，≥0；非支付手续费/包材，v2.3 N-1）',
  currency          CHAR(3)       NOT NULL,
  fx_rate           DECIMAL(18,8) NOT NULL DEFAULT 1,
  settle_currency   CHAR(3)       NOT NULL DEFAULT 'CNY',
  unit_landed_cost  DECIMAL(18,6) DEFAULT NULL COMMENT '成交时落地成本（结算币种）',
  tax_amount        DECIMAL(18,6) DEFAULT NULL COMMENT '价外税外加/价内税 memo（按 tax_inclusive 分支）',
  tax_rate          DECIMAL(8,4)  DEFAULT NULL,
  tax_inclusive     TINYINT       NOT NULL DEFAULT 0 COMMENT '0 价外税 1 价内税（快照自价目/店铺配置，v2.3 N-4）',
  order_lang        VARCHAR(10)   NOT NULL COMMENT '下单语言',
  fulfillment_mode  TINYINT       NOT NULL COMMENT '实际值来自 ChannelResolveRespDTO.fulfillmentMode（L4），L3 仅兜底（N-2/I-15）',
  sku_type          TINYINT       NOT NULL,
  bom_version       INT           DEFAULT NULL COMMENT '组合装 BOM 版本',
  product_version   INT           NOT NULL DEFAULT 0 COMMENT '成交时 product_sku.version',
  is_custom         TINYINT       NOT NULL DEFAULT 0 COMMENT '是否 POD 定制行',
  custom_design_file_id BIGINT   DEFAULT NULL COMMENT '定制设计文件 infra_file.id（排产直连）',
  snapshot_json     JSON          NOT NULL COMMENT '其余快照明细（§6.4，含 customParams）',
  status            TINYINT       NOT NULL DEFAULT 0,
  creator           VARCHAR(64)   NOT NULL DEFAULT '',
  create_time       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater           VARCHAR(64)   NOT NULL DEFAULT '',
  update_time       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted           BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  KEY idx_order (order_id),
  KEY idx_sub (sub_order_id),
  KEY idx_product (tenant_id, product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单行（唯一快照位置）';

-- ============ 23. 子订单 ============
CREATE TABLE order_sub_order (
  id               BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id        BIGINT       NOT NULL DEFAULT 0,
  order_id         BIGINT       NOT NULL,
  sub_no           VARCHAR(64)  NOT NULL,
  split_reason     VARCHAR(128) NOT NULL DEFAULT '' COMMENT '多值逗号分隔',
  warehouse_ref    BIGINT       DEFAULT NULL COMMENT '外置仓库引用（WMS 未建）',
  fulfillment_mode TINYINT      NOT NULL,
  goods_amount     DECIMAL(18,6) NOT NULL DEFAULT 0,
  discount_amount  DECIMAL(18,6) NOT NULL DEFAULT 0,
  shipping_amount  DECIMAL(18,6) NOT NULL DEFAULT 0,
  allocated_fee    DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '收入侧价外附加汇总（v2.3 N-1）',
  tax_amount       DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '价外税外加/价内税 memo 汇总（v2.3 N-4）',
  pay_amount       DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '子订单买家含税应付汇总（v2.3 由 payable_amount 改名，N-5）',
  refunded_amount  DECIMAL(18,6) NOT NULL DEFAULT 0,
  expect_ship_time DATETIME(3)  DEFAULT NULL,
  status           TINYINT      NOT NULL DEFAULT 0 COMMENT '字典 order_sub_status',
  creator          VARCHAR(64)  NOT NULL DEFAULT '',
  create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater          VARCHAR(64)  NOT NULL DEFAULT '',
  update_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted          BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_sub (order_id, sub_no),
  KEY idx_status (tenant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='子订单（可独立履约单元）';

-- ============ 24. 包裹 ============
CREATE TABLE order_package (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id     BIGINT        NOT NULL DEFAULT 0,
  order_id      BIGINT        NOT NULL,
  sub_order_id  BIGINT        NOT NULL,
  package_no    VARCHAR(64)   NOT NULL,
  tracking_no   VARCHAR(64)   DEFAULT NULL,
  carrier       VARCHAR(64)   DEFAULT NULL,
  weight_g      INT           DEFAULT NULL,
  length_mm     DECIMAL(10,2) DEFAULT NULL,
  width_mm      DECIMAL(10,2) DEFAULT NULL,
  height_mm     DECIMAL(10,2) DEFAULT NULL,
  customs_split TINYINT       NOT NULL DEFAULT 0 COMMENT '1 报关拆包产生',
  status        TINYINT       NOT NULL DEFAULT 0 COMMENT '字典 order_package_status',
  creator       VARCHAR(64)   NOT NULL DEFAULT '',
  create_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater       VARCHAR(64)   NOT NULL DEFAULT '',
  update_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sub_package (sub_order_id, package_no),
  KEY idx_tracking (tracking_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='包裹';

-- ============ 25. 发货单 + 明细 ============
CREATE TABLE order_shipment (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT      NOT NULL DEFAULT 0,
  order_id       BIGINT      NOT NULL,
  sub_order_id   BIGINT      NOT NULL,
  package_id     BIGINT      NOT NULL,
  shipment_no    VARCHAR(64) NOT NULL,
  ship_time      DATETIME(3) DEFAULT NULL,
  delivered_time DATETIME(3) DEFAULT NULL,
  status         TINYINT     NOT NULL DEFAULT 0 COMMENT '字典 order_shipment_status',
  creator        VARCHAR(64) NOT NULL DEFAULT '',
  create_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64) NOT NULL DEFAULT '',
  update_time    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)      NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_shipment_no (shipment_no),
  KEY idx_package (package_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='发货单';

CREATE TABLE order_shipment_item (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  tenant_id     BIGINT      NOT NULL DEFAULT 0,
  shipment_id   BIGINT      NOT NULL,
  order_item_id BIGINT      NOT NULL,
  qty           INT         NOT NULL COMMENT '本次发货数量（支持部分发货）',
  creator       VARCHAR(64) NOT NULL DEFAULT '',
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater       VARCHAR(64) NOT NULL DEFAULT '',
  update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       BIT(1)      NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  KEY idx_shipment (shipment_id),
  KEY idx_item (order_item_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='发货明细';

-- ============ 26. 售后（补发/换货） ============
CREATE TABLE order_after_sale (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id         BIGINT       NOT NULL DEFAULT 0,
  order_id          BIGINT       NOT NULL,
  order_item_id     BIGINT       NOT NULL COMMENT '原订单行',
  type              TINYINT      NOT NULL COMMENT '1 补发 2 换货 3 退货退款',
  new_order_item_id BIGINT       DEFAULT NULL,
  qty               INT          NOT NULL DEFAULT 1,
  refund_amount     DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '本次退款金额（原币）',
  reason            VARCHAR(255) DEFAULT NULL,
  status            TINYINT      NOT NULL DEFAULT 0,
  creator           VARCHAR(64)  NOT NULL DEFAULT '',
  create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater           VARCHAR(64)  NOT NULL DEFAULT '',
  update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted           BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  KEY idx_order (order_id),
  KEY idx_item (order_item_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='售后工单';

-- ============ 26.1 订单费用 ============
CREATE TABLE order_order_fee (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id     BIGINT        NOT NULL DEFAULT 0,
  order_id      BIGINT        NOT NULL,
  fee_type      TINYINT       NOT NULL COMMENT '1 平台佣金 2 履约配送费 3 支付手续费 4 仓储费 5 广告分摊 6 其他',
  amount        DECIMAL(18,6) NOT NULL,
  currency      CHAR(3)       NOT NULL,
  fx_rate       DECIMAL(18,8) NOT NULL DEFAULT 1,
  settle_amount DECIMAL(18,6) NOT NULL DEFAULT 0 COMMENT '结算币种金额',
  charge_time   DATETIME(3)   DEFAULT NULL,
  source        VARCHAR(32)   NOT NULL DEFAULT 'PLATFORM_BILL' COMMENT 'PLATFORM_BILL/MANUAL/ALLOCATED',
  settle_month  VARCHAR(7)    DEFAULT NULL COMMENT 'yyyy-MM，仓储费等期间费用按月',
  creator       VARCHAR(64)   NOT NULL DEFAULT '',
  create_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater       VARCHAR(64)   NOT NULL DEFAULT '',
  update_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  KEY idx_order_fee (tenant_id, order_id, fee_type),
  KEY idx_month_fee (tenant_id, settle_month, fee_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单费用（佣金/配送/手续费/仓储）';

-- ============ 27. 抓单异常池 ============
CREATE TABLE order_parse_exception (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id         BIGINT       NOT NULL DEFAULT 0,
  shop_id           BIGINT       NOT NULL,
  platform_order_no VARCHAR(64)  NOT NULL,
  raw_payload       JSON         NOT NULL,
  fail_type         TINYINT      NOT NULL COMMENT '1 解析失败 2 SKU 不存在 3 价格缺失 4 其他 5 定制参数缺失',
  fail_msg          VARCHAR(512) DEFAULT NULL,
  retry_count       INT          NOT NULL DEFAULT 0,
  status            TINYINT      NOT NULL DEFAULT 0 COMMENT '0 待处理 1 已处理 2 忽略',
  creator           VARCHAR(64)  NOT NULL DEFAULT '',
  create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater           VARCHAR(64)  NOT NULL DEFAULT '',
  update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted           BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  KEY idx_status (tenant_id, status, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='抓单异常池（不猜不解）';
```

### 8.5 字典与菜单 seed（附录 B 展开）

| 脚本 | 内容 |
|---|---|
| `sql/mysql/cbe-dict.sql` | `system_dict_type` / `system_dict_data`：`product_template_lifecycle`、`product_variant_lifecycle`、`product_sku_lifecycle`、`product_sku_type`、`product_fulfillment_mode`、`product_purchase_type`、`product_cost_type`、`product_attr_type`、`product_compliance_status`（资质行）、**`product_sku_compliance_status`（SKU 汇总，v2.3 N-7 新增）**、`product_cert_type`、`product_size_system`、`product_customs_mode`、`product_print_method`、`shop_listing_status`、`order_status`、`order_sub_status`、`order_package_status`、`order_shipment_status`、`order_split_reason`、`order_fee_type`（共 **21** 类，取值见附录 B） |
| `sql/mysql/cbe-menu.sql` | `system_menu`：产品管理（款式/变体/SKU/成本/关务/合规/组合装/多语言/尺码/分类/品牌）、渠道管理（店铺/Listing/映射/价目/汇率）、订单履约（订单/子订单/包裹/发货/售后/异常池）；权限码见 §9.3 |

### 8.6 容量与索引评估

| 表 | 预估量级 | 主要查询 | 索引结论 |
|---|---|---|---|
| `product_sku` | 10 万~50 万 | 按编码/变体/状态/负责人 | 现有 4 个索引足够 |
| `product_variant_attr` | 50 万~200 万 | 按属性筛选 | `idx_key_value` 支撑等值；`idx_key_num` 支撑区间 |
| `product_sku_i18n` | 50 万~300 万（× 语种） | 按 SKU 批量取 | `uk_sku_lang` 覆盖 |
| `shop_channel_sku` | 100 万~500 万，只增 | 按 `(shop_id, seller_sku, 时间)` | `idx_shop_sku_from` 覆盖；历史增长需按 `effective_to < now-3y` 归档到 `_his` 表（运维项，非本期） |
| `shop_channel_sku_price` | 300 万+ | 按店铺/币种/时间 | `idx_lookup` 覆盖 |
| `order_order_item` | 千万级 | 按订单/产品/状态 | 3 个索引；`snapshot_json` 不建索引、不参与筛选 |
| `product_event_outbox` | 高 | 按状态 + 重试时间 | `idx_status_retry`；投递成功后按 `create_time` 定期清理（保留 7 天） |
---

## 9. 接口契约

### 9.1 模块与装配

| 项 | 内容 |
|---|---|
| 新模块 | `cbe-module-product-api` / `cbe-module-product-server`（一期）；`cbe-module-shop-api` / `cbe-module-shop-server`（二期）；`cbe-module-order-api` / `cbe-module-order-server`（三期） |
| 根 `pom.xml` | `<modules>` 增加对应模块（当前无 product 模块，仅有注释的 `cbe-module-mall`） |
| `cbe-server/pom.xml` | 把已注释的 `cbe-module-product-server` 从"商城相关模块"注释块移到主依赖区 |
| 包路径 | `cn.cbe.module.product.*`：`controller/admin/<聚合>/{XxxController, vo/}`、`service/<聚合>`、`dal/dataobject/<聚合>`、`dal/mysql/<聚合>`、`convert`、`enums`、`api`（RPC 实现）、`framework`（数据权限、缓存配置） |
| 服务名 | `spring.application.name = product-server`（网关已有 `/admin-api/product/** → grayLb://product-server`；`shop-server`、`order-server` 需新增路由与灰度元数据） |
| Swagger 分组 | 各模块 `Configuration` 调用 `CbeSwaggerAutoConfiguration.buildGroupedOpenApi("product")`（当前仓库只有 `all` 分组，需补） |
| 依赖方向 | 只允许 `shop-server` / `order-server` 依赖 `product-api`；`product-server` 不依赖任何其他 `-server`（I-2 验收项） |

### 9.2 RPC 能力型 Api

#### 9.2.1 `product-api`（一期，4 个能力型 Api）

```java
public interface ApiConstants {
    String NAME = "product-server";
    String PREFIX = RpcConstants.RPC_API_PREFIX + "/product";
}

@FeignClient(name = ApiConstants.NAME)
public interface ProductSkuApi {

    /** 批量取履约快照；单次上限 500，超出由调用方分批；超时 800ms */
    @PostMapping(ApiConstants.PREFIX + "/sku/snapshot-list")
    CommonResult<List<SkuSnapshotRespDTO>> getSkuSnapshotList(@RequestBody Collection<Long> ids);

    /** 存在性校验（同步，允许缓存 60s）；超时 500ms，失败进异常池不重试 */
    @PostMapping(ApiConstants.PREFIX + "/sku/validate-list")
    CommonResult<List<Long>> validateSkuExists(@RequestBody Collection<Long> ids);

    /** 列表展示用瘦身 DTO（不含成本与关务） */
    @PostMapping(ApiConstants.PREFIX + "/sku/simple-list")
    CommonResult<List<SkuSimpleRespDTO>> getSkuSimpleList(@RequestBody Collection<Long> ids);
}

@FeignClient(name = ApiConstants.NAME)
public interface ProductVariantApi {
    /** 变体属性；返回 Map<variantId, Map<attrKey, attrValue>> */
    @PostMapping(ApiConstants.PREFIX + "/variant/attr-map")
    CommonResult<Map<Long, Map<String, String>>> getVariantAttrMap(@RequestBody Collection<Long> variantIds);

    /** 尺码体系换算：给定尺码组与目标体系，返回 canonical → label */
    @GetMapping(ApiConstants.PREFIX + "/size/mapping")
    CommonResult<Map<String, String>> getSizeMapping(@RequestParam("sizeGroupId") Long sizeGroupId,
                                                     @RequestParam("sizeSystem") String sizeSystem);
}

@FeignClient(name = ApiConstants.NAME)
public interface ProductTemplateApi {
    @PostMapping(ApiConstants.PREFIX + "/template/list")
    CommonResult<List<TemplateRespDTO>> getTemplateList(@RequestBody Collection<Long> ids);
}

@FeignClient(name = ApiConstants.NAME)
public interface ProductComplianceApi {
    /** 刊登前与下单前合规校验：返回不合规明细，空列表表示通过 */
    @PostMapping(ApiConstants.PREFIX + "/compliance/validate")
    CommonResult<List<ComplianceViolationRespDTO>> validateCompliance(@RequestBody ComplianceValidateReqDTO reqDTO);
}
```

`SkuSnapshotRespDTO` 字段（订单行直接落库，字段集冻结）：

```
id, skuCode, skuName, skuType, fulfillmentMode, stockMode, variantId, templateId,
weightG, lengthMm, widthMm, heightMm,
standardCost, costCurrency, landedCost, landedCostCurrency,
draftingStatus, complianceStatus, lifecycleStatus, presaleDays, version, updateTime,
i18n{SkuI18nDTO}, images[], customs{...}, compliance[], bundleComponents[]
```

> **`fulfillmentMode` 语义收窄（v2.3 修 N-2 / I-15）**：该字段在本 DTO 中**仅是 L3 `product_sku.fulfillment_mode` 默认值**，用于主数据展示与 L4 缺失时的兜底；订单行 `order_order_item.fulfillment_mode` 的正常取值来源是 `ChannelResolveRespDTO.fulfillmentMode`（L4 实际值），抓单编排不得用本字段覆盖解析结果（§5.6）。

`ComplianceValidateReqDTO`：`{ Collection<Long> skuIds; String market; String shopId? ; boolean onlyEffective; }`。

#### 9.2.2 `shop-api`（二期，4 个能力型 Api）

```java
@FeignClient(name = "shop-server")
public interface ShopChannelSkuApi {
    /** 抓单批量解析：带成交时间做区间匹配；单次上限 500；超时 800ms */
    @PostMapping("/rpc-api/shop/channel-sku/resolve-batch")
    CommonResult<List<ChannelResolveRespDTO>> resolveBatch(@RequestBody ChannelResolveReqDTO reqDTO);
}

@FeignClient(name = "shop-server")
public interface ShopChannelPriceApi {
    /** 按成交时刻 + 币种取价目 */
    @PostMapping("/rpc-api/shop/channel-price/list")
    CommonResult<List<ChannelPriceRespDTO>> getPriceList(@RequestBody ChannelPriceReqDTO reqDTO);
}

@FeignClient(name = "shop-server")
public interface ShopFxRateApi {
    /** 批量取汇率；缺失返回 null，由调用方决定是否进异常池 */
    @PostMapping("/rpc-api/shop/fx-rate/batch")
    CommonResult<Map<String, BigDecimal>> getRateBatch(@RequestBody FxRateReqDTO reqDTO);
}

@FeignClient(name = "shop-server")
public interface ShopInfoApi {
    @PostMapping("/rpc-api/shop/info/list")
    CommonResult<List<ShopRespDTO>> getShopList(@RequestBody Collection<Long> ids);
}
```

`ChannelResolveReqDTO`：`{ Long shopId; LocalDateTime occurredAt; List<ChannelKeyDTO> keys; }`，`ChannelKeyDTO`：`{ String sellerSku; String childAsin; String fnsku; }`。
`ChannelResolveRespDTO`（**v2.3 修 N-2：补 `fulfillmentMode`，I-15 集成断言从此取数**）：

```
{
  ChannelKeyDTO key;
  Long productId;
  Long channelSkuId;          // 成交时刻命中的 shop_channel_sku 区间行 id（快照引用）
  Integer fulfillmentMode;    // L4 实际履约模式 1~5（取自命中区间行，正常路径必填非空）
  String matchType;           // SELLER_SKU / CHILD_ASIN / FNSKU / NONE
  LocalDateTime matchedFrom;  // 命中区间的 effective_from（审计/回溯）
}
```

> 降级约定：`matchType=NONE` 时 `productId/channelSkuId/fulfillmentMode` 均为 `null`，调用方写 `order_parse_exception`，不用 L3 默认值猜模式；命中但 `fulfillmentMode=null`（仅历史脏数据）时调用方允许回退 `SkuSnapshotRespDTO.fulfillmentMode` 并记 `fulfillmentSource=L3_DEFAULT` + WARN（§5.6）。

`ChannelPriceReqDTO`（**v2.3 随 N-6 改键明确契约**）：`{ Long shopId; LocalDateTime occurredAt; List<ChannelPriceKeyDTO> keys; }`，`ChannelPriceKeyDTO`：`{ String sellerSku; String currency; }`；`ChannelPriceRespDTO`：`{ String sellerSku; String currency; Long priceId; BigDecimal listPrice; BigDecimal salePrice; BigDecimal minPrice; Integer taxInclusive; BigDecimal taxRate; LocalDateTime effectiveFrom; }`。取价寻址键为 `(shopId, sellerSku, currency)` + `occurredAt` 区间匹配，**不含 `channelSkuId`**。

批量契约统一约束（技术 P1-9）：

| 约束 | 值 |
|---|---|
| 单次批量上限 | 500 条，超出由调用方分批（服务端 `@Size(max = 500)` 校验并返回参数错误） |
| 超时 | 读取类 500~800ms；解析类 800ms |
| 降级 | 解析失败/超时 → 进 `order_parse_exception`，**不猜、不按字符串规则硬解**、不阻塞其他订单 |
| 缓存 | 调用方本地 Caffeine 60s + 服务端 Redis 5min（§9.4） |
| 幂等 | 全部为读接口，天然幂等；写接口不做 RPC 暴露 |

### 9.3 `/admin-api` 接口清单与权限码

前缀由 `WebProperties.adminApi`（`/admin-api` + `**.controller.admin.**`）自动注入，Controller 上的 `@RequestMapping` **不带** `/admin-api`。

| 聚合 | 路径 | 权限码 | 说明 |
|---|---|---|---|
| 分类 | `/product/category/create|update|delete|get|list` | `product:category:create/update/delete/query` | 树形 |
| 品牌 | `/product/brand/...` | `product:brand:*` | 分页 + 导出 |
| 款式 | `/product/template/...`（含 `page` / `export-excel`） | `product:template:*` | 导出用 `@ApiAccessLog(operateType = EXPORT)` |
| 维度定义 | `/product/template/attr-def/list|save` | `product:template:update` | 随款式保存 |
| 变体 | `/product/variant/...` | `product:variant:*` | 含 `page` |
| 变体属性 | `/product/variant/attr/list|save` | `product:variant:update` | 保存时重算 `attrs_hash` |
| 属性值字典 | `/product/attr-value/...` | `product:attr-value:*` | 含 i18n 子接口 |
| 尺码 | `/product/size/group/*`、`/product/size/mapping/*` | `product:size:*` | — |
| SKU | `/product/sku/...`（`page` / `export-excel` / `update-status` / `batch-update-status`） | `product:sku:*` | 无 `price` 字段 |
| SKU 多语言 | `/product/sku/i18n/save|list` | `product:sku-i18n:update/query` | — |
| SKU 图片 | `/product/sku/image/save|list` | `product:sku:update` | — |
| 成本 | `/product/sku/cost/list|save|history` | `product:sku-cost:*` | `save` 走区间切换 |
| 货源 | `/product/sku/source/list|save|switch` | `product:sku-source:*` | `switch` = 区间切换 |
| 关务 | `/product/sku/customs/get|save` | `product:sku-customs:*` | 按 `destCountry` |
| 合规 | `/product/sku/compliance/list|save|revoke` | `product:sku-compliance:*` | `revoke` 置 `status=4`，不删 |
| 组合装 | `/product/bundle/list|save|publish` | `product:bundle:*` | `publish` 升 `bom_version` |
| 店铺 | `/shop/info/...` | `shop:info:*` | 二期 |
| Listing | `/shop/listing/...` | `shop:listing:*` | 二期 |
| 渠道映射 | `/shop/channel-sku/`**`bind`**`|`**`unbind`**`|list|page` | `shop:channel-sku:bind/query` | **无 delete**（I-6） |
| 渠道价目 | `/shop/channel-price/list|save` | `shop:channel-price:*` | 二期 |
| 汇率 | `/shop/fx-rate/list|save|refresh` | `shop:fx-rate:*` | 二期 |
| 订单 | `/order/order/...` | `order:order:*` | 三期 |
| 子订单/包裹/发货 | `/order/sub-order/*`、`/order/package/*`、`/order/shipment/*` | `order:fulfillment:*` | 三期 |
| 售后 | `/order/after-sale/*` | `order:after-sale:*` | 三期 |
| 异常池 | `/order/parse-exception/page|retry|ignore` | `order:parse-exception:*` | 三期 |
| 订单费用 | `/order/fee/list|save|import-bill` | `order:fee:*` | 三期；`import-bill` 导入平台账单（含仓储费月度） |
| 分摊重算 | `/order/order/reallocate` | `order:order:update` | 三期；折扣/运费变更后按 §6.6 重算，幂等 |

统一约定（沿用仓库既有形态）：

- 返回 `CommonResult<T>`；分页 `PageParam` / `PageResult<T>`；`@Validated` + `@Valid`。
- 权限 `@PreAuthorize("@ss.hasPermission('...')")`；导出 `@ApiAccessLog(operateType = EXPORT)` + `ExcelUtils`。
- 请求/响应 VO 与 DO 分离，转换用 MapStruct `XxxConvert.INSTANCE`。
- 时间字段统一 `LocalDateTime`（`DATETIME(3)` 对应 `LocalDateTime`，需 `@JsonFormat` 或在全局配置）。

### 9.4 缓存契约

| Key | 内容 | TTL | 失效触发 |
|---|---|---|---|
| `product:sku:snapshot:{tenantId}:{skuId}` | 快照 DTO | 10 min | `PRODUCT_SKU_CHANGED` / `PRODUCT_COST_CHANGED` / `PRODUCT_CUSTOMS_CHANGED` |
| `product:sku:i18n:{tenantId}:{skuId}:{lang}` | 多语言 | 30 min | `PRODUCT_SKU_I18N_CHANGED` |
| `shop:channel_sku:map:{tenantId}:{shopId}:{sellerSku}` | **v2.3 扩字段（N-2）**：`{productId, channelSkuId, fulfillmentMode, effectiveFrom}`（当前未失效区间） | 5 min | `SHOP_CHANNEL_SKU_CHANGED`（含切模式/改绑，切换写库后主动 evict） |
| `shop:channel_price:{tenantId}:{shopId}:{sellerSku}:{currency}` | **v2.3 新增（N-6）**：当前未失效价目 `{priceId, listPrice, salePrice, minPrice, taxInclusive, taxRate, effectiveFrom}`；键不含 `channelSkuId`，切模式不失效价目缓存 | 5 min | `SHOP_PRICE_CHANGED` |
| `shop:fx:{tenantId}:{from}:{to}:{date}` | 汇率 | 24 h | 定时刷新 |

实现：Spring Cache + `TenantRedisCacheManager`（已内置租户隔离）；本地二级缓存（Caffeine，60s）仅用于 RPC 读路径，可通过配置开关关闭。

> **历史成交时间不走"当前值"缓存（v2.3 明确，N-2/N-6）**：上述缓存只承载 `effective_to=9999` 的当前区间；`resolveBatch` / 取价携带的 `occurredAt` 落在历史区间时，服务端直接查区间表（`effective_from <= occurredAt < effective_to`），返回该历史区间行的 `fulfillmentMode` 与价格，不得用缓存中的当前值回溯，避免模式/价格切换后历史订单被新值污染。

### 9.5 事件契约

事件类型（一期）：`PRODUCT_TEMPLATE_CHANGED`、`PRODUCT_VARIANT_CHANGED`、`PRODUCT_SKU_CREATED`、`PRODUCT_SKU_CHANGED`、`PRODUCT_SKU_I18N_CHANGED`、`PRODUCT_COST_CHANGED`、`PRODUCT_SOURCE_CHANGED`、`PRODUCT_CUSTOMS_CHANGED`、`PRODUCT_COMPLIANCE_CHANGED`、`PRODUCT_BOM_CHANGED`、`PRODUCT_OFF_SHELF`；
（二期）`SHOP_LISTING_CHANGED`、`SHOP_CHANNEL_SKU_CHANGED`、`SHOP_PRICE_CHANGED`；
（三期）`ORDER_CREATED`、`ORDER_SPLIT`、`PACKAGE_CREATED`、`ORDER_SHIPPED`、`AFTER_SALE_CREATED`。

投递链路（技术 P1-8）：

```
业务写 + outbox 落库（同一本地事务）
   ↓ afterCommit 立即尝试投递（失败不影响主事务）
Redis Stream（key 由 TenantRedisMessageInterceptor 追加 tenantId）
   ↓ 消费组 + pending 自动重投（框架 RedisPendingMessageResendJob）
消费端按 eventId 幂等
   ↓ 补偿：XXL-Job 每分钟扫描 status=0/2 且 next_retry_time<=now，重投（指数退避，最多 8 次）
```

消息体：

```json
{
  "eventId": "8f3a...-uuid",
  "eventType": "PRODUCT_SKU_CHANGED",
  "tenantId": 1,
  "aggregateType": "SKU",
  "aggregateId": 10086,
  "version": 7,
  "changedFields": ["weightG", "lengthMm", "widthMm"],
  "occurredAt": "2026-12-29T10:00:00.123",
  "payload": { "skuCode": "SKU-0001", "weightG": 350 }
}
```

规则：`changedFields` 供消费方短路（只关心自己字段时不处理）；同一 `(aggregateType, aggregateId, eventType, version)` 唯一，由 outbox UK 保证；**不使用 Redis pub/sub 投递领域事件**（无 ack，重启丢消息）。

---

## 10. 三期实施划分与验收

### 10.1 分期总览

| 期 | 范围 | 表数 | 交付物 | 依赖 |
|---|---|---|---|---|
| **一期** | product 域 L1/L2/L3 + 属性/多语言/尺码/成本/货源/关务/合规/组合装 + 市场映射 + 4 个 RPC Api + outbox | 20 | 模块 api/server、`sql/mysql/cbe-product.sql`、`cbe-dict.sql`、`cbe-menu.sql`、单测 | 无（可独立验收） |
| **二期** | shop 域 店铺/Listing/映射/价目/汇率 + 4 个 RPC Api + 解析能力 | 5 | `cbe-module-shop-*`、`cbe-shop.sql`、网关路由、灰度元数据 | 一期 |
| **三期** | order 履约：四层结构、8 类拆单、金额分摊、费用与利润、四套状态机、快照（含定制）、异常池、售后 | 9 | `cbe-module-order-*`、`cbe-order.sql`、履约页面 | 一期 + 二期 |

> **D5 默认：三期制。** 一期不依赖 L4 也能独立验收（主数据 + 快照契约），这是把风险前置拆分的核心理由。若业务要求"抓单必须同步上线"，则二期与一期合并，工期与联调复杂度上升（见 §11 D5 备选）。

### 10.2 一期工作分解

| 编号 | 工作 | 产物 |
|---|---|---|
| P1-1 | 建表脚本 + 字典 + 菜单 seed | `sql/mysql/cbe-product.sql` 等 3 个脚本 |
| P1-2 | 模块骨架（pom、包结构、启动类扫描、Swagger 分组） | 2 个 Maven 模块 |
| P1-3 | L1/L2：款式、维度定义、变体、属性、尺码、分类、品牌 | DO/Mapper/Service/Controller/VO/Convert |
| P1-4 | L3：SKU 主表、多语言、图片 | 同上 |
| P1-5 | 成本/货源（区间切换 + 乐观锁 + FOR UPDATE） | Service + 单测（并发切换） |
| P1-6 | 关务/合规（默认 + 国家覆盖、区间不重叠校验、market↔country 映射） | Service + 单测 |
| P1-7 | 组合装（BOM 版本、环检测、展开算法） | Service + 单测 |
| P1-8 | 4 个 RPC Api + 实现 + 缓存 | api 模块 + `api/` 包 |
| P1-9 | outbox + XXL-Job 投递 + 事件发布切面 | `framework/event` |
| P1-10 | 数据权限注册、`@TenantIgnore` 判定、反射单测 | 配置类 + 单测 |
| P1-11 | 前端：产品管理 4~5 组页面（款式/变体/SKU/成本关务/组合装） | `cbe-ui` 页面 + api |

### 10.3 验收断言（可机械执行）

| 期 | 断言 | 验证方式 |
|---|---|---|
| 一期 | I-2：产品契约与 `product_*` 表无平台标识 | `grep -riE "asin|seller_sku|fnsku|msku" cbe-module-product-api/src` 为空；DDL 检查 |
| 一期 | I-7：所有 DO 均为 `TenantBaseDO` 子类或带 `@TenantIgnore` | 反射单测遍历 `cn.cbe.module.product..dal.dataobject` |
| 一期 | I-8：所有 UK 以 `tenant_id` 打头 | 解析 DDL 脚本断言 |
| 一期 | I-9：`product_sku` 无售价字段 | 反射单测断言字段名不含 `price`（除 `standard_cost`） |
| 一期 | I-10：组合装 `stock_mode` 恒 2 | Service 单测：创建 `sku_type=3` 且 `stock_mode=1` 抛异常 |
| 一期 | I-12：换货源后 `product_sku.id` 不变 | 集成测试：切换货源前后 id 相同、`product_sku_source` 两条区间 |
| 一期 | I-5：并发改价不产生两条未失效 | 并发测试 20 线程切换价目，断言 UK 冲突被捕获且最终仅一条 `effective_to=9999` |
| 一期 | I-11：事务回滚不投递事件 | 单测 mock 投递，断言回滚后 outbox 无记录、无消息 |
| 一期 | I-10/I-13：组合装与定制参数边界 | 单测：`sku_type=3` 且 `stock_mode=1` 抛异常；`product_sku` 反射无 `custom*` 字段；BOM 深度 4 保存报错 |
| 一期 | N-3：`customs_mode` 落列且默认值正确（v2.3 强化） | DDL 断言：`product_sku.customs_mode` 默认 **2**、`product_sku_bundle.customs_mode` 默认 1，两表均含该列；单测：非组合装（`sku_type≠3`）传入 1 被服务端纠正为 2 且落库恒 2；组合装创建未显式指定时 Service 显式置 **1**，显式传 2 时落 2 |
| 一期 | S-1：覆盖族无 delete | Controller 映射扫描：`product_sku_i18n`/`customs`/`variant-attr` 无 `delete` 路径；`product_attr_value` 下线走 `status=1` |
| 一期 | S-2：market↔country 映射可用 | 单测：`EU` 展开为 27 国；`product_sku_customs` 缺任一国家时该市场判不可售 |
| 一期 | N-7：无 L4 时合规状态恒「未上架」 | DDL 断言 `product_sku.compliance_status` 默认 2；单测：一期环境（shop 模块未装配）新建 SKU、写入/变更资质后触发重算，结果恒为 `2 未上架`，不抛异常、不产生 0/1；反射/字典检查汇总字典为 `product_sku_compliance_status` |
| 二期 | 解析带成交时间正确回溯 | 集成测试：改绑后用 30 天前 `occurredAt` 解析得旧 `productId` 与旧区间 `fulfillmentMode` |
| 二期 | 解析失败进异常池不猜 | 单测：未命中返回 NONE（`fulfillmentMode=null`），调用方写入 `order_parse_exception`，不用 L3 默认模式兜底 |
| 二期 | I-15/N-2：解析契约返回实际履约模式（v2.3 强化） | 集成测试：`resolveBatch` 响应含 `fulfillmentMode`（=命中 `shop_channel_sku` 区间值），订单行 `fulfillment_mode` 与 DTO 一致且快照 `fulfillmentSource=L4`；同一 SKU 美国店 FBA、日本店 FBM 各取各值，L3 不变；命中脏数据走兜底时记 `L3_DEFAULT` 且有 WARN |
| 二期 | N-6：切模式不断价目（v2.3 新增） | DDL 断言价目 UK 为 `(tenant_id, shop_id, seller_sku, currency, effective_to)` 且无 `channel_sku_id` 列；集成测试：同一 `(shop_id, seller_sku, currency)` 切换履约模式产生新 `shop_channel_sku` 行后，按切换前后 `occurredAt` 均能取到对应价目区间，**价目表无新增复制行**；缓存键不含 `channelSkuId` |
| 三期 | 8 类拆因各有一条用例 | 拆单引擎参数化测试 |
| 三期 | I-14：金额分摊守恒（v2.3 含税费分支与字段改名） | 参数化单测分别覆盖**价外税**（US/CA：`pay=goods-discount+shipping+allocated_fee+tax`）与**价内税**（EU/JP：`tax` 不另加、仅 memo 且不超过含税净额）；子订单 `SUM(pay_amount)==order.pay_amount`；尾差落在最大行（并列归最小 id）；DDL/DO/VO grep 无 `payable_amount` 残留（N-5，设计文档改名说明除外） |
| 三期 | 部分退款金额不越界 | 单测：`refunded_amount <= pay_amount`；冲减顺序为 优惠→运费→商品→税 |
| 三期 | 利润口径闭合（v2.3 含 N-1 不双扣） | 单测：佣金/配送费/**支付手续费**/仓储费均落 `order_order_fee`；`landed_cost` 不含 `cost_type=7`（默认配置）；`allocated_fee` 仅含白名单价外附加且利润公式不将其作为成本扣减；同一笔手续费/包材/仓储在三入口（§6.7.4）只出现一次，重复路由被拒绝或对账作业检出 |
| 三期 | 定制参数必须落库 | JSON Schema 断言 `customParams` 五字段齐全；POD 行缺 `designFileId` 进异常池 `fail_type=5` |
| 三期 | 父订单状态由子订单聚合 | 单测：子订单全发完 → 父订单 60；部分发 → 50 |
| 三期 | 快照字段完整（§6.4 清单） | JSON Schema 校验 `snapshot_json` + 独立列非空断言 |
| 三期 | 部分发货数量守恒 | 单测：`Σ shipment_item.qty <= order_item.qty`，超额抛异常 |

### 10.4 交付物清单

```
sql/mysql/
  cbe-product.sql      一期 20 张表
  cbe-shop.sql         二期 5 张表
  cbe-order.sql        三期 9 张表
  cbe-dict.sql         21 类字典（附录 B；v2.3 新增 product_sku_compliance_status）
  cbe-menu.sql         菜单 + 权限码（§9.3）
docs/adr/              ADR-07~12 归档（D6 默认入库）
cbe-module-product-api / -server
cbe-module-shop-api / -server
cbe-module-order-api / -server
cbe-ui/src/api/{product,shop,order}/、src/views/{product,shop,order}/
```

> 仓库现状：无 `sql/` 目录，仅 `script/sharding`、`script/seata` 两个 demo 脚本；docker-compose 挂载的 `../../sql/mysql/ruoyi-vue-pro.sql` 亦缺失。建库脚本需随一期一并补齐，否则无法联调。

---

## 11. 决策点详述（D1~D7 已确认；D8 v2.2 新增；D9 v2.3 新增）

> 本节保留每个决策点的**默认结论、备选方案、理由、影响、风险**，作为决策记录（ADR 式留痕）。D1~D7 已由用户于 2026-12-29 确认按默认结论执行，**v2.2/v2.3 保持不变**；备选方案不再作为实施选项，仅供后续复盘与变更评审参考。D8 为 v2.2 因业务复核 M-4 新增，由架构师定死并知会用户。**D9 为 v2.3 因业务主管复审 N-6 新增的建表前架构裁决**（价目键与模式区间解耦），由架构师定稿并在 §0.5 登记。

### D1 产品库是否按租户隔离 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **按租户隔离**：`product_*` / `shop_*` / `order_*` 全部继承 `TenantBaseDO`，`tenant_id` 入表且入 UK 首位 |
| **备选** | 平台级共享（`@TenantIgnore`），多租户共用一套产品库，靠数据权限隔离 |
| **理由** | ① 各租户 SKU 编码体系独立，共享库需全局唯一编码 + 跨租户授权，复杂度陡增；② 框架默认走租户过滤（见 §7.1），共享必须显式 `@TenantIgnore`，逆默认而行；③ 未来若要做"平台统一商品库"，可再抽出只读共享层，成本低于反向拆解 |
| **影响** | 19 张表 DDL、全部 UK 结构、全部 Mapper 查询、反射单测 I-7 |
| **风险** | 同一实物在多个租户重复建档（跨租户复用能力弱）；如需跨租户复用，另建"公共款库"导出机制 |

### D2 店铺是否等于租户 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **租户 ⊃ 多店铺**：`tenant_id` 做数据隔离，`shop_id` 做业务归属，两层并存 |
| **备选** | 一租户一店铺（`shop_id` 可退化为租户别名，L4 可省 `shop_id`） |
| **理由** | 跨境电商常态是一主体多店多站点（Amazon US/JP/DE + 独立站）；若一租户一店，后续加店必须拆租户，数据迁移成本极高 |
| **影响** | 解析契约必须带 `shopId`；L4 全部 UK 含 `shop_id`；价目表冗余 `shop_id`/`marketplace`；数据权限可选再按 `shop_id` 收一层 |
| **风险** | 店铺维度权限若不落地，同租户内跨店越权；建议二期补"店铺级数据权限"（按 `shop_id` 的 `ResourceDataPermissionRule` 绑定） |

### D3 换货源/采购类型是否新建 L3 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **不新建**：改 `purchase_type` 字段 + `product_sku_source` 区间切换；**仅当"库存不可互换"才新建 L3**（包装规格/装箱数不同、定制策略不同、成本结构不可互换） |
| **备选** | 一律新建 L3（每次换货源产生新实例，历史订单挂旧实例） |
| **理由** | ① 库存连续性：换货源若不换 id，补货点、在途、历史订单无需迁移；② 编码爆炸：一律新建会让 `sku_code` 随供应商切换线性增长，而 `sku_code` 永不复用；③ 与 I-12 一致 |
| **影响** | 判据写成 `SkuService` 注释与评审清单；L2→L3 一对多的解释改为"包装规格/定制策略"（v1 原文作废） |
| **风险** | 若业务实际按"供应商批次"核算成本与库存，则不新建会丢失批次维度；缓解：`product_sku_cost` 带 `source_type/source_id`，可按采购单回溯批次成本 |

### D4 成本是否本期自建 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **本期自建** `product_sku_cost`（6 类成本 + 区间 + 版本），采购单来源先手工录入 + 预留 `source_type=2` 接口 |
| **备选** | 只存 `product_sku.standard_cost` 单值，明细等 production/财务域 |
| **理由** | 订单快照需要 `landed_cost`（业务 P0-1 明确要求），而 production 域在仓库中不存在；不自建会阻塞三期，且后期补版本表要改订单快照契约 |
| **影响** | 一期增加 1 张表 + 成本计算器 + 单测；财务/采购需提供录入界面 |
| **风险** | 与未来 production 域成本模块重复建设；缓解：`source_type/source_id` 预留，未来以 production 为主数据、本表为投影 |

### D5 shop / order 是否本期范围 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **三期制**：一期 product（L1~L3 + Api）、二期 shop（L4 + 价目 + 解析）、三期 order（履约）。**本轮只交付设计**，开发从一期启动 |
| **备选** | shop 与 product 同期（因抓单强依赖 L4）；order 更晚 |
| **理由** | ① 一期不依赖 L4 即可独立验收（主数据 + 快照契约冻结）；② 二期依赖一期的 `productId` 契约，先冻结契约再建映射，返工少；③ 一次性开三个模块，review 带宽与联调成本不可控 |
| **影响** | 一期交付后仍无法跑通抓单闭环，需业务侧接受"阶段性半成品" |
| **风险** | 若业务要求"先跑通抓单"，则一期二期必须合并，建议合并时把 L4 表提前到一期建（仅表 + 解析契约，不建价目与页面） |

### D6 ADR 是否入库 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **入库**：ADR-07~12 归档到 `docs/adr/`，同时本文第 1 节"设计不变量 I-1~I-12"作为先行判据（即使 ADR 未入库，验收已可执行） |
| **备选** | 不入库，仅以本文档为唯一判据 |
| **理由** | 技术评审 P0-6：仓库内无任何 ADR（`grep ADR-0/ADR-1` 仅命中本附件），第七节验收"对齐 ADR-08 §3.3"无法执行；不变量条款把不可判定的"ADR 一致性"转成可机械校验的断言 |
| **影响** | 需补 6 份 ADR 摘要（每份 1 页：决策、背景、后果、验证条款） |
| **风险** | ADR 原文在团队外部，摘要可能失真；缓解：摘要由业务主管复核签字 |

ADR ↔ v2 章节映射（入库时逐条核对）：

| ADR | 主题 | v2 落点 |
|---|---|---|
| ADR-07 | 产品域独立双模块 | §9.1 |
| ADR-08 | 主数据四层 | §2、§3~§5、I-4 |
| ADR-09 | 渠道标识主权归 shop | §5、I-2/I-3 |
| ADR-10 | 工厂维度外置 | §3.7（`capacity_ref` 删除）、§4.5 |
| ADR-11 | 变更事件形态 | §9.5、I-11 |
| ADR-12 | 3~4 个能力型 Api | §9.2（product 4 个、shop 4 个） |

### D7 表前缀 —— ✅ 已确认（用户，2026-12-29）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已确认（用户，2026-12-29）**，按默认结论执行；备选方案保留为决策记录，不再作为实施选项 |
| **默认结论** | **`product_` / `shop_` / `order_`**，与模块名、网关路由（`/admin-api/product`）、服务名（`product-server`）三位一体 |
| **备选** | `pdm_` / `som_` / `ord_`（v1 原方案） |
| **理由** | ① 仓库现有前缀即模块名（`system_` / `infra_`），沿用可让"看到表名就知道去哪个模块找代码"；② MyBatis-Plus 代码生成器、网关路由、Feign 服务名零映射成本；③ 引入 `pdm`/`som` 两套新词根，收益仅为"看起来像 DDD"，代价是全员记忆负担 |
| **影响** | 全量 DDL 与 Mapper 表名；越晚改成本越高（一期建表前必须定） |
| **风险** | 若 ADR-06 已明确前缀约定，则以其为准（需先入库 ADR-06 原文核对） |

### D8 履约模式的承载层（v2.2 新增，架构师定稿，供用户知会）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已于 v2.2 定死（架构师）**；D1~D7 不受影响。若用户对"履约模式下沉到 L4"有异议，可按变更流程改写 I-15 与 §4.9，但会影响二期 `shop_channel_sku` 结构与抓单解析 |
| **默认结论** | **`product_sku.fulfillment_mode` = 默认值；实际履约模式由 `shop_channel_sku.fulfillment_mode` 承载**；`product_sku_fulfillment` 降级为三期可选扩展（仅在需要同市场双轨时启用） |
| **备选** | ① 一期就建 `product_sku_fulfillment` 多行表（复杂度前置，但能覆盖同市场双轨）；② 允许为换模式新建 L3（**已否决**，违反 I-12 且编码爆炸） |
| **理由** | ① 履约模式取决于店铺/市场/平台仓覆盖，本质是"渠道 × 商品"属性；② L4 已有 `(shop_id, seller_sku)` 区间，可直接表达"3 月起 FBA 切 FBM"；③ 不新建 L3，历史订单、库存、成本全部连续；④ 一期无需为"未来可能的多模式"提前造表，符合最小复杂度 |
| **影响** | 二期 `shop_channel_sku` 增 `fulfillment_mode` 列；拆单引擎取模式时按 I-15 取值链；一期 L3 字段语义收窄为"默认值" |
| **风险** | 若某市场确需 FBA/FBM 双轨分流（按库存可用量动态选路），L4 单值不够 → 三期启用 `product_sku_fulfillment`，届时 L4 值退化为"该市场首选模式" |

### D9 渠道价目键是否绑定模式区间行（v2.3 新增，N-6 架构师定稿）

| 项 | 内容 |
|---|---|
| **状态** | ✅ **已于 v2.3 定死（架构师，2026-12-29）**；源自业务主管 v2.2 复审 N-6（建表前修正项）。D1~D8 不受影响 |
| **背景** | D8 把实际履约模式放在 `shop_channel_sku`，而该表按 I-6 属区间/流水族——切模式 = 旧行失效 + 新行插入（新 `id`）。v2.2 的 `shop_channel_sku_price` 以 `channel_sku_id` 为 UK 前缀，价目因此挂在将失效的旧区间行上，新模式行无价，形成断链 |
| **默认结论** | **价目改用稳定渠道业务身份为键**：`UNIQUE (tenant_id, shop_id, seller_sku, currency, effective_to)`；价目表删除 `channel_sku_id` 列、新增 `seller_sku` 冗余列；价目区间与履约模式区间是**两条独立时间轴**，抓单按 `occurredAt` 在各自区间独立匹配；切模式**不同事务复制价目**。订单行保留 `channel_sku_id` 仅作成交时模式区间的快照引用 |
| **备选** | ① 切模式时同事务把全部有效价目复制到新 `channel_sku_id`（**否决**：复制放大且产生重复有效区间，价目历史被模式切换切碎；未来任何区间属性切换都要重复该动作，漏复制即出线上事故）；② 价目改挂 `listing_id`（**否决**：价目粒度是 MSKU × 币种，listing 是平台父体，键粒度不匹配）；③ 履约模式改为行内 UPDATE 不做区间（**否决**：违反 I-6 区间族只增不改与历史可回溯，3 月前订单无法按当时模式重放） |
| **理由** | ① 价目与履约模式的变化频率、触发原因、生效时点均不同，本就是两个独立时间维度；② `(shop_id, seller_sku)` 是抓单主标识（I-2 允许在 shop 域存在），跨模式区间稳定不变；③ 不复制、不联动，写路径最简单，断链类缺陷从结构上消失；④ 一期尚未建表、无存量数据迁移成本 |
| **影响** | §5.4 键与规则重写；§8.3 `shop_channel_sku_price` DDL 删列/加列/改 UK；§9.2.2 `ChannelPriceReqDTO`/`ChannelPriceRespDTO` 契约；§9.4 新增价目缓存 key；§10.3 增 N-6 回归断言；风险 R-16 |
| **风险** | 若业务出现"同一 MSKU 换绑到另一个 L3 商品"（罕见，通常应换新 MSKU），价目会随 `(shop_id, seller_sku)` 延续到新商品——换绑场景需在改绑事务中显式决定价目失效或沿用，并由改绑接口给出确认提示；`seller_sku` 若被平台修改（Amazon 一般不可改）按新渠道身份走新价目区间 |

---

## 12. 风险登记册

| 编号 | 风险 | 等级 | 缓解措施 |
|---|---|---|---|
| R-1 | 7 个决策点未确认即开工，DDL 返工 | 高 | 本轮先确认 D1/D2/D7（影响全量表结构），D3~D6 可与一期并行确认 |
| R-2 | 组合装"无独立库存"与业务实际备货习惯冲突 | 中 | 固化规则写入文档 + 提供"新建备货型单品"的替代路径；上线前用真实订单验证可用量推导 |
| R-3 | 区间表只增不删，长期表膨胀 | 中 | 二期补归档作业（`effective_to < now-3y` 迁 `_his`）；本期先建监控指标 |
| R-4 | `attrs_hash` 需跨表维护，旁路写属性会破坏唯一性 | 中 | 只允许 `VariantService.saveAttrs()` 写入；Mapper 层不暴露 `product_variant_attr` 的裸更新 |
| R-5 | 合规区间重叠只能应用层校验 | 中 | 写入时 `SELECT ... FOR UPDATE` 锁 `product_sku` 行 + 唯一键兜底 + 定期巡检作业 |
| R-6 | 抓单解析缓存脏读（映射刚改绑） | 中 | 事件驱动失效 + TTL 上限 5min；改绑接口返回后主动 evict |
| R-7 | 多语言/关务/合规字段变化频繁，快照膨胀 | 中 | `snapshot_json` 只存必要字段；`order_order_item` 不建 JSON 索引 |
| R-8 | `shop` / `order` 模块从零起，工期被低估 | 高 | 分期交付 + 每期独立验收断言；一期不承诺抓单闭环 |
| R-9 | 仓库无 `sql/` 目录、docker-compose 挂载缺失 | 中 | 一期补 `sql/mysql/*.sql` 并修正 compose 挂载路径，纳入 CI 校验 |
| R-10 | 数据权限规则未注册导致"全员可见全部产品" | 高 | §7.2 配置类 + 单测：不同 dept 用户查询 `page` 结果集不相交 |
| R-11 | **退货回流闭环未设计**（已知缺口，§6.8） | 高 | 四期补 `return_*` 表与库存回补；三期为退款登记，退货入库人工处理 |
| R-12 | 金额分摊尾差与平台账单不一致（0.01 级） | 中 | 尾差归最大行（§6.6）；对账作业比对 `order_order` 汇总与 `order_order_fee` 合计，差异超阈值告警 |
| R-13 | **费用双扣（v2.3 N-1 扩展）**：同一笔支出在 `product_sku_cost`（landed）、`order_order_fee`、`allocated_fee` 三个入口重复归集——含支付手续费同时进行级 `allocated_fee` 与 `fee_type=3`、包材同时进 `cost_type=4` 与包装费、仓储费二选一开关被同时开启 | 高（v2.2 为中，N-1 复核定为阻断级口径风险） | §6.7.4 **三入口互斥矩阵** + 写入路由顺序（B 收入附加／C 平台账单费用／A 版本化成本）；`allocated_fee` 白名单且 ≥0，禁止手续费/包材/佣金/配送/仓储进入；租户级配置 `cost.warehouse.includeInLanded` 单开关，打开时校验 `order_order_fee(fee_type=4)` 不重复落库（§6.7.2）；§10.3 互斥单测 + 三期对账作业按订单比对三入口合计 |
| R-14 | 覆盖族无 delete，误操作无法"撤销" | 低 | 覆盖族变更记审计日志（`updater/update_time` + 事件 outbox），以事件回放替代删除 |
| R-15 | **价内/价外税口径错配（v2.3 N-4 新增）**：`tax_inclusive` 未快照或与平台实际口径不一致（如把 EU 价内税当价外税另加），导致 I-14 守恒式用错分支、`pay_amount` 虚增/虚减、退款税额错误 | 中 | `tax_inclusive` 随价目配置与抓单报文双来源核对后快照到订单/行；I-14 按标志分支断言（价内税 memo 上限约束）；抓单重算税额与报文差异超 0.01 进 `order_parse_exception`/告警；新平台接入沙箱先验证 US/CA（价外）与 EU/JP（价内）两类税单 |
| R-16 | 价目键迁移到 `(shop_id, seller_sku, currency)` 后，历史 `channel_sku_id` 寻址的报表/缓存误用（v2.3 N-6/D9） | 中 | 订单行保留 `channel_sku_id` 仅作成交快照引用；价目查询统一走 `ChannelPriceApi` 新契约；代码评审禁止价目 Mapper 按 `channel_sku_id` 过滤；二期上线前以集成测试覆盖切模式回溯（§10.3 N-6 断言） |

---

## 附录 A：v1 → v2 表名与结构对照

| v1 | v2 | 变化 |
|---|---|---|
| `pdm_template` | `product_template` | 前缀变更；`hs_code_ref`→`hs_code`；补 `owner_user_id`/`dept_id` |
| `pdm_template_diy_attr` | `product_template_attr_def` | 补 `is_size`/`size_group_id` |
| `pdm_variant` | `product_variant` | 前缀变更；**补 `attrs_hash` 列定义**；删 `cost_ref`/`package_ref`/`capacity_ref` |
| `pdm_variant_attr` | `product_variant_attr` | 补 `value_num`/`value_date` + 查询索引 |
| （无） | `product_attr_value` / `_i18n` | 新增：属性值字典 + 多语言 |
| （无） | `product_size_group` / `_mapping` | 新增：尺码体系映射 |
| （无） | `product_category` / `product_brand` | 新增：消除悬空引用 |
| （无） | `product_market_country` | v2.2 新增：`market` ↔ `dest_country` 映射（平台级） |
| `pdm_sku` | `product_sku` | 前缀变更；`dim_mm`→3 列 + 生成列；`price_baseline`→`standard_cost`（去售价）；补 `sku_type`/`fulfillment_mode`/`stock_mode`/`presale_days`/`owner_user_id`/`dept_id` |
| （无） | `product_sku_i18n` / `_image` | 新增：多语言、图片 |
| （无） | `product_sku_cost` | 新增：成本版本（替代 `cost_ref`） |
| （无） | `product_sku_source` | 新增：货源主备（替代 `source_ref`） |
| （无） | `product_sku_customs` | 新增：关务要素 |
| （无） | `product_sku_compliance` | 新增：分市场合规 |
| `pdm_sku_bundle` | `product_sku_bundle` | 补 `bom_version`/区间/UK |
| （无） | `product_event_outbox` | 新增：事件原子性 |
| `som_channel_listing` | `shop_channel_listing` | 前缀变更；补 `marketplace`/`owner_user_id`/区间 UK |
| `som_channel_sku` | `shop_channel_sku` | **补 `shop_id`/`platform`/`marketplace` 冗余列**（修 UK 引用不存在列）；UK 改区间范式 |
| （无） | `shop_channel_sku_price` | 新增：渠道价目 |
| （无） | `shop_info` / `shop_fx_rate` | 新增：店铺主档、汇率 |
| `ord_order_item`（v1 仅提及） | `order_order` / `order_order_item` / `order_sub_order` / `order_package` / `order_shipment` / `_item` / `order_after_sale` / `order_parse_exception` | 新增：完整履约四层结构 |
| （无） | `order_order_fee` | v2.2 新增：佣金/配送费/手续费/仓储费（利润口径） |

## 附录 B：字典清单（`cbe-dict.sql`）

| 字典类型 | 取值 |
|---|---|
| `product_template_lifecycle` | 0 开发中 / 1 已定稿 / 2 停产 |
| `product_variant_lifecycle` | 0 开发中 / 1 可建 SKU / 2 停用 |
| `product_sku_lifecycle` | 0 草稿 / 1 待上架 / 2 在售 / 3 停售 / 4 淘汰 |
| `product_sku_type` | 1 备货 / 2 按单生产(POD) / 3 组合装 |
| `product_fulfillment_mode` | 1 FBA / 2 FBM / 3 3PL / 4 POD / 5 预售 |
| `product_purchase_type` | 1 备货采购 / 2 一件代发 / 3 自产 |
| `product_cost_type` | 1 采购 / 2 头程 / 3 关税 / 4 包材 / 5 组装 / 6 其他 / 7 仓储（默认不计入落地成本） |
| `product_attr_type` | 1 枚举 / 2 文本 / 3 数值 / 4 日期 |
| `product_customs_mode` | 1 按成分分别申报（组合装创建时显式置 1）/ 2 整体申报（**默认值**，非组合装固定 2；v2.3 N-3） |
| `product_print_method` | DTG / DTF / 刺绣 / UV / 热转印 |
| `product_compliance_status` | **资质行状态**（`product_sku_compliance.status`）：0 待提交 / 1 已提交 / 2 生效 / 3 过期 / 4 拒绝 |
| `product_sku_compliance_status` | **SKU 汇总状态**（`product_sku.compliance_status`，v2.3 N-7 新增字典）：0 合规 / 1 不合规 / 2 未上架（无在售市场；一期无 L4 恒为 2，DDL 默认 2） |
| `product_cert_type` | CE / FCC / PSE / CPC / MSDS / UL / RoHS |
| `product_size_system` | US / EU / UK / JP / CN / universal |
| `shop_listing_status` | 0 草稿 / 1 在售 / 2 停售 / 3 被平台下架 |
| `order_status` | 0 待付款 / 10 已付款 / 20 待拆分 / 30 已拆分 / 40 履约中 / 50 部分发货 / 60 已发货 / 70 已完成 / 80 已关闭 / 90 退款 |
| `order_sub_status` | 0 待分配 / 10 已分配 / 20 拣货中 / 30 待发货 / 40 已发货 / 50 已完成 / 60 已取消 |
| `order_package_status` | 0 待打包 / 10 已打包 / 20 已交运 / 30 运输中 / 40 已签收 / 50 异常 |
| `order_shipment_status` | 0 待发货 / 10 已发货 / 20 已签收 / 30 已退回 |
| `order_split_reason` | OUT_OF_STOCK / MULTI_WAREHOUSE / BUNDLE_SPLIT / CUSTOMS_SPLIT / PARTIAL_SHIP / AFTER_SALE / PRESALE_DELAY |
| `order_fee_type` | 1 平台佣金 / 2 履约配送费 / 3 支付手续费 / 4 仓储费 / 5 广告分摊 / 6 其他 |

字典编码统一 `product_*` / `shop_*` / `order_*` 前缀，与 `DictTypeConstants` 常量类一一对应。

## 附录 C：命名与术语

| 术语 | 定义 |
|---|---|
| L1 款式模板（内部父体） | 一类产品的定义，不可售、无库存、无价格 |
| L2 变体（内部子体） | 款式下的规格组合，仍不可售 |
| L3 交易实例（产品/SKU） | 唯一可定价（成本基准）、可履约、可报关的单位 |
| L4 渠道标识 | 平台父体（Listing）与子体（MSKU/Child ASIN），主权归 shop |
| 平台父体 | Amazon Parent ASIN 等虚拟容器，无库存无价格 |
| MSKU / seller_sku | 卖家自定义渠道 SKU，抓单主标识 |
| 落地成本 landed_cost | 采购 + 头程 + 关税 + 包材 + 组装 + 其他 的合计 |
| 结算币种 settle_currency | 我方记账币种（默认 CNY） |
| 区间表 | 用 `effective_from/effective_to` 表达有效期、只增不改的表 |
| 主数据表 | 允许逻辑删除、编码永不复用的表 |
| 覆盖族 | `(owner, key)` 即业务主键的配置型子表，覆盖更新、不删除（如 i18n、关务要素） |
| 定制参数 | 买家成交时提供的 POD 输入（图案/文字/位置/工艺），只存在订单行（I-13） |
| 金额分摊 | 把订单级优惠/运费/价外附加按规则拆到订单行与子订单，尾差归最大行（§6.6） |
| `pay_amount` | 买家**含税实付总额**（v2.3 N-5 统一命名，替代草稿中的 `payable_amount`）；价外税含外加税额，价内税不另加内含税额（I-14） |
| 价外税 / 价内税 | 价外税（US/CA，`tax_inclusive=0`）：税款在标价之外由买家承担、外加进 `pay_amount`；价内税（EU/JP，`tax_inclusive=1`）：税款已含在售价中，`tax_amount` 仅作收入内税额拆分（memo） |
| `allocated_fee`（v2.3 语义） | 订单行上的**收入侧价外附加分摊**（礼品包装/加急/定制加价等，白名单、≥0）；不是成本费用科目，支付手续费与包材禁止进入（§6.7.4） |
| 两条独立时间轴（D9） | 渠道价目区间（`shop_channel_sku_price`，键 `(shop_id,seller_sku,currency)`）与履约模式区间（`shop_channel_sku`，键 `(shop_id,seller_sku)`）各自按 `effective_from/to` 回溯，切换模式不复制价目 |
| 三入口互斥（N-1） | 同一笔费用只能归入 落地成本 `product_sku_cost`／费用表 `order_order_fee`／行附加收入 `allocated_fee` 之一，禁止双扣（§6.7.4） |

命名规范：表名 `模块_聚合`（下划线小写）；字段 `snake_case`；DO 类 `XxxDO`；VO 分 `XxxSaveReqVO` / `XxxPageReqVO` / `XxxRespVO`；Mapper `XxxMapper`；转换 `XxxConvert`；RPC 接口 `XxxApi` + 实现 `XxxApiImpl`。

---

## 决策确认记录（D1~D7 已确认，2026-12-29；D8 v2.2 定稿；D9 v2.3 定稿）

| 编号 | 决策点 | 默认结论 | 确认结果 |
|---|---|---|---|
| D1 | 产品库是否按租户隔离 | 按租户隔离 | ✅ 已确认（用户，2026-12-29） |
| D2 | 店铺是否等于租户 | 租户 ⊃ 多店铺 | ✅ 已确认（用户，2026-12-29） |
| D3 | 换货源/采购类型是否新建 L3 | 不新建（仅"库存不可互换"时新建） | ✅ 已确认（用户，2026-12-29） |
| D4 | 成本是否本期自建 | 本期自建版本表 | ✅ 已确认（用户，2026-12-29） |
| D5 | shop / order 是否本期范围 | 三期划分，本期只交付设计 | ✅ 已确认（用户，2026-12-29） |
| D6 | ADR 是否入库 | 入库，并以 §1 不变量作先行判据 | ✅ 已确认（用户，2026-12-29） |
| D7 | 表前缀 | `product_` / `shop_` / `order_` | ✅ 已确认（用户，2026-12-29） |
| D8 | 履约模式承载层（v2.2 新增） | L3 为默认值，实际以 `shop_channel_sku` 承载 | ✅ 已定稿（架构师，2026-12-29，供用户知会） |
| D9 | 价目键与模式区间解耦（v2.3 新增，N-6） | 价目键 `(tenant_id, shop_id, seller_sku, currency, effective_to)`，切模式不复制价目 | ✅ 已定稿（架构师，2026-12-29，§0.5 登记、供用户知会） |

**结论**：本文档（**v2.3**）为**定稿版**。D1~D8 与已确认版本完全一致、编号与结论不变。业务主管 v2.2 复审结论为**通过**（前一轮 10 条意见全部落实）；复审另提的 7 条开发前收口项 **N-1~N-7（2 阻断 + 4 建表前修正 + 1 一期口径）已在本版全部修复并于 §0.5 登记**，对应不变量（I-14/I-15）、DDL（§8.2~§8.4）、接口契约（§9.2/§9.4）、验收断言（§10.3）、字典（附录 B，21 类）、风险（R-13 扩展、R-15/R-16 新增）与决策 D9 均已同步。文档已具备进入一期开发（先出 `cbe-product.sql` / `cbe-dict.sql` / `cbe-menu.sql` 与 product 模块骨架）的条件，**待用户下达开工指令**；本轮仍只改方案、不写代码。

**变更控制**：定稿后如需改动上述任一决策，须走变更评审（说明触发原因、影响面、迁移方案），并同步升版本文档至 v2.4+，不得在实现中静默偏离。



