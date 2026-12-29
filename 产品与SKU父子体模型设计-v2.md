# 跨境电商订单履约系统：产品 / SKU / 父子体模型设计 v2

> **版本**：**v2.1（定稿版，替代 v2 与 2026-12-28 的 v1）**
> **定稿日期**：2026-12-29　**基线仓库**：`cbe-pod`（Spring Boot 3.5.16 / MyBatis-Plus 3.5.18.1 / JDK 17，分支 `trae/agent-2cf5d4046164a832`）
> **状态**：✅ **已定稿** —— 第 11 节 D1~D7 七个决策点已由用户于 2026-12-29 全部确认，均按默认结论执行。
> **版本说明**：v2.1 相对 v2 **仅**将 7 个决策点由「待确认」标记为「已确认」并声明定稿；模型分层、表结构、DDL 草案、接口契约、三期划分均无变更。
> **本轮范围**：只做文档更新与发布，**不写代码**。
> **评审输入**：技术评审结论「需调整」+ 业务评审结论「需调整」（8 条 P0）。

---

## 0. 摘要

### 0.1 本轮结论

v2 在 v1 的四层模型（L1 款式模板 / L2 变体 / L3 交易实例 / L4 渠道标识）之上，补齐了业务侧 8 条 P0 与技术侧 6 条 P0 + 12 条 P1，形成可施工方案：

- **L3 只承载"能定价、能履约、能报关"的身份与成本基准**，售价下沉到 `shop_channel_sku_price`，成本版本化到 `product_sku_cost`。
- **多语言、尺码体系、关务、分市场合规** 各有独立表，不塞 JSON。
- **组合装固化为"无独立库存 + 成分推导"**，并明确拣货展开、定价口径、报关口径、BOM 版本快照四条规则。
- **订单层四层结构**（父订单 → 子订单 → 包裹 → 发货单）+ 8 类拆分原因 + 四套状态机，订单行快照按"可查询字段独立列 + 其余 JSON"划分。
- **多租户、数据权限、区间唯一、逻辑删除语义、事件原子性** 全部落为可机械校验的"设计不变量"（第 1 节 I-1~I-12）。
- **交付物补齐**：全量 DDL 草案（§8）、字典与菜单清单（附录 B）、接口契约与权限码（§9）、三期划分与验收断言（§10）。

### 0.2 七个决策点速览（详见第 11 节，均 ✅ 已确认（用户，2026-12-29），按默认结论执行）

| 编号 | 决策点 | 默认结论 | 备选 | 状态 |
|---|---|---|---|---|
| D1 | 产品库是否按租户隔离 | **按租户隔离**（`TenantBaseDO` + `tenant_id`，UK 含 `tenant_id`） | 平台级共享 + `@TenantIgnore` | ✅ 已确认（用户，2026-12-29） |
| D2 | 店铺是否等于租户 | **租户 ⊃ 多店铺**（`tenant_id` 与 `shop_id` 两层） | 一租户一店铺 | ✅ 已确认（用户，2026-12-29） |
| D3 | 换货源/采购类型是否新建 L3 | **不新建**，改字段 + 货源版本表；仅"库存不可互换"才新建 L3 | 一律新建 L3 | ✅ 已确认（用户，2026-12-29） |
| D4 | 成本是否本期自建 | **本期自建** `product_sku_cost`（版本化，含头程/关税/包材） | 只存 `standard_cost` 单值 | ✅ 已确认（用户，2026-12-29） |
| D5 | shop / order 是否本期范围 | **三期制**：一期 product、二期 shop、三期 order；本期只交付设计 | shop 与 product 同期 | ✅ 已确认（用户，2026-12-29） |
| D6 | ADR 是否入库 | **入库**（`docs/adr/`），本文第 1 节不变量先行作为替代判据 | 不入库，以本文为判据 | ✅ 已确认（用户，2026-12-29） |
| D7 | 表前缀 | **`product_` / `shop_` / `order_`**（与模块名、路由、服务名一致） | `pdm_` / `som_` / `ord_` | ✅ 已确认（用户，2026-12-29） |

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
| **I-6** | 区间表禁止逻辑删除（`deleted` 恒 0，不提供 delete 接口）；主数据表允许逻辑删除且 **UK 不含 `deleted`**，删除后编码永久占用 | 接口清单无 `channel-sku/delete`；DDL 中主数据 UK 不含 `deleted` |
| **I-7** | 租户表必须继承 `TenantBaseDO` 且 DDL 含 `tenant_id`；平台级共享表必须加 `@TenantIgnore` 并在 DDL 注释标注 `[平台级]` | 反射单测：所有 `*DO` 必为 `TenantBaseDO` 子类或带 `@TenantIgnore` |
| **I-8** | 唯一键一律以 `tenant_id` 打头（平台级共享表除外） | DDL 检查 |
| **I-9** | 价格不落 L3：L3 只有成本基准（`standard_cost` / `cost_currency`）；售价在 `shop_channel_sku_price` | `product_sku` 无 `price`/`sale_price` 字段 |
| **I-10** | 组合装（`sku_type=3`）一律 `stock_mode=2`（成分推导），**不持有独立库存**；订单行展开成分拣货；BOM 版本写入订单快照 | 单测：组合装 SKU 不允许 `stock_mode=1`；订单行快照含 `bomVersion` |
| **I-11** | 事件必须经 `product_event_outbox` 与业务同事务落库后投递，带 `eventId` / `version` / `changedFields`；消费端按 `eventId` 幂等 | 单测：事务回滚时无消息投递；重复投递消费一次 |
| **I-12** | `template_code` / `variant_code` / `sku_code` 永不复用；`product_sku.id` 不因改价、改图、换货源、换履约模式而变更 | 代码评审 + 集成测试：改货源后 `product_sku.id` 不变 |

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
| `fulfillment_mode` | 1 FBA / 2 FBM / 3 3PL / 4 POD / 5 预售（字典 `product_fulfillment_mode`） |
| `stock_mode` | 1 实物库存 / 2 成分推导（`sku_type=3` 固定为 2，I-10） |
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
| `sku_id` / `cost_type` | `cost_type`：1 采购 / 2 头程 / 3 关税 / 4 包材 / 5 组装 / 6 其他 |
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

`product_sku.compliance_status` 是汇总值（存在任一 `market` 到期即为"不合规"），由事件驱动重算，不作为判据来源。

### 4.8 组合装 `product_sku_bundle`（业务 P0-6，固化规则）

**二选一结论（固化为规则，不再讨论）**：

> 组合装（`sku_type=3`）**不持有独立物理库存**，`stock_mode` 恒为 2（成分推导）。可用量 = `MIN(floor(成分可用量 / qty))`。若业务需要独立备货，**必须新建一个备货型单品 SKU**，不得给组合装加库存。

| 规则项 | 口径 |
|---|---|
| 库存 | 成分推导（不建独立库存，不做两层盘点） |
| 拣货 | 订单行按 BOM 展开为成分拣货任务；**不拆子订单**，只拆拣货明细 |
| 定价 | 组合装整体定价（`shop_channel_sku_price` 挂在组合装 SKU 上）；成分价格仅作成本核算，不作为售价 |
| 报关 | 可配置 `customs_mode`：1 按成分分别申报（拆包）/ 2 按组合装整体申报；默认 1 |
| 成本 | `landed_cost = Σ(成分 landed_cost × qty) + 组装成本(cost_type=5)` |
| BOM 版本 | `bom_version` 单调递增；订单行快照记录 `bomVersion` + 成分明细 JSON，成分后续变更不影响历史订单 |

表结构：`(bundle_sku_id, component_sku_id, qty, sort, bom_version, effective_from, effective_to)`。

约束：`UNIQUE (bundle_sku_id, component_sku_id, effective_to)`、`KEY (component_sku_id)`、`CHECK qty > 0`；应用层校验：禁止自引用（`bundle_sku_id != component_sku_id`）、禁止环（展开深度上限 3 层）、禁止成分含自身类型的组合装嵌套超过 2 层。

### 4.9 履约模式与 `sku_type`（业务 P0-5）

| `fulfillment_mode` | 含义 | 影响 |
|---|---|---|
| 1 FBA | 平台仓发货 | 库存归平台，`fnsku` 仅作贴标；拆单按平台仓 |
| 2 FBM | 自发货 | 库存归我方仓，走多仓分配 |
| 3 3PL | 第三方海外仓 | 同 FBM，仓库外置 |
| 4 POD | 按单生产 | 无现货库存，`sku_type=2`，履约时长按生产周期 |
| 5 预售 | 延迟发货 | `presale_days` 必填，允许超承诺发货期，拆单不因"未到货"报异常 |

一个 SKU 原则上单值；若需"FBA + FBM 双轨"，二期扩展 `product_sku_fulfillment`（`sku_id, mode, warehouse_ref, priority, enabled`），本期不建，`product_sku.fulfillment_mode` 作为默认值。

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

### 5.4 `shop_channel_sku_price`（渠道价目，业务 P0-1）

| 字段 | 说明 |
|---|---|
| `channel_sku_id` / `shop_id` / `marketplace` | `shop_id`/`marketplace` 冗余以便按店铺批量取价 |
| `currency` | 售卖币种（USD/JPY/EUR…） |
| `list_price` / `sale_price` / `min_price` | 划线价 / 促销价 / 底价（`DECIMAL(18,6)`） |
| `tax_inclusive` / `tax_rate` | 是否含税价、税率（欧盟/日本必需） |
| `effective_from` / `effective_to` | 区间，哨兵 |

约束：`UNIQUE (channel_sku_id, currency, effective_to)`、`KEY (shop_id, marketplace, currency, effective_from)`。

规则：L3 **不含任何售价字段**（I-9）；同一 SKU 在多市场多币种各有价目行；下单时按"成交时刻 + 币种"取价，取不到则进异常池，不做默认值兜底。

### 5.5 `shop_fx_rate`

`(from_currency, to_currency, rate, rate_type, effective_date)`，`UNIQUE (tenant_id, from_currency, to_currency, rate_type, effective_date)`。`rate_type`：1 平台结算汇率 / 2 银行 / 3 手工。取汇率规则：按 `effective_date <= 成交日` 取最近一条，缺失则取前一日，仍缺则报错进异常池。

### 5.6 抓单解析契约与缓存

```
抓单报文 (shop_id, seller_sku / child_asin / fnsku, 成交时间 occurred_at)
  → ① ShopChannelSkuApi.resolveBatch(批量, 带 occurred_at)  [命中缓存]
  → productId
  → ② ProductSkuApi.getSkuSnapshotList(批量)                [命中缓存]
  → 订单行落库：独立列 + snapshot_json
  → ③ 库存占用 → 拆单 → 拣货 → 发货 → 报关 → 成本 → 利润 → 售后
```

解析优先级：`seller_sku`（最可靠）→ `child_asin` → `fnsku`；三者都未命中进 `order_parse_exception`（`fail_type=1`），**禁止按 SKU 字符串规则截取硬解**（v1 反模式 6 保留）。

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
| `order_order` | `shop_id`、`platform_order_no`（`UNIQUE (shop_id, platform_order_no)`）、`order_lang`、`currency`、`fx_rate`、`settle_currency`、`pay_amount`、`settle_amount`、`tax_amount`、`buyer_country`、`pay_time`、`ship_deadline`、`presale`、`status` |
| `order_order_item` | `order_id`、`sub_order_id`、`product_id`、`seller_sku`（回溯用，非主数据）、`channel_sku_id`、`qty`、`unit_price`、`currency`、`fx_rate`、`settle_currency`、`unit_landed_cost`、`tax_amount`、`tax_rate`、`order_lang`、`fulfillment_mode`、`sku_type`、`bom_version`、`product_version`、`snapshot_json`、`status` |
| `order_sub_order` | `order_id`、`sub_no`、`split_reason`、`warehouse_ref`（外置）、`fulfillment_mode`、`expect_ship_time`、`status` |
| `order_package` | `sub_order_id`、`order_id`、`package_no`、`tracking_no`、`carrier`、`weight_g`、`length_mm/width_mm/height_mm`、`customs_split`、`status` |
| `order_shipment` | `package_id`、`order_id`、`sub_order_id`、`shipment_no`、`ship_time`、`delivered_time`、`status` |
| `order_shipment_item` | `shipment_id`、`order_item_id`、`qty` |
| `order_after_sale` | `order_id`、`order_item_id`、`type`（1 补发 / 2 换货 / 3 退货退款）、`new_order_item_id`、`qty`、`reason`、`status` |
| `order_parse_exception` | `shop_id`、`platform_order_no`、`raw_payload`、`fail_type`（1 解析失败 / 2 SKU 不存在 / 3 价格缺失 / 4 其他）、`fail_msg`、`retry_count`、`status` |

### 6.4 订单快照字段清单（业务 P0-8）

划分原则（替代 v1 的"一个 JSON 全塞"）：**要查询/聚合/对账的字段独立成列；其余进 `snapshot_json`；两者一次写入、永不再算。**

| 独立列（可查询） | JSON 内字段（展示/回溯） |
|---|---|
| `currency`、`fx_rate`、`settle_currency`、`unit_price`、`unit_landed_cost`、`tax_amount`、`tax_rate`、`order_lang`、`fulfillment_mode`、`sku_type`、`bom_version`、`product_version` | `i18nName`、`dims{length,width,height,weightG}`、`customs{originCountry,hsCode,declareName,declarePrice,declareCurrency,legalUnit,isBattery,isDangerous}`、`compliance[{market,certType,status,validTo}]`、`bundleComponents[{skuId,qty,cost}]`、`parentListing{parentSku,parentAsin,variationTheme}`、`images[]` |

规则：

- 快照是**唯一允许的冗余位置**（I-4），不可回写主数据。
- `product_version` 记录成交时 `product_sku.version`，用于事后核对"这个价格/重量是基于哪一版主数据"。
- 组合装行的 `bundleComponents` 必须落库，成分后续变更不影响历史订单的拣货与成本追溯。
- 父体信息只作为 `parentListing` 展示字段，不参与任何计算（I-1）。

### 6.5 四套状态机与字典

| 层级 | 状态（字典编码） | 迁移约束 |
|---|---|---|
| 父订单 | `order_status`：0 待付款 / 10 已付款 / 20 待拆分 / 30 已拆分 / 40 履约中 / 50 部分发货 / 60 已发货 / 70 已完成 / 80 已关闭 / 90 退款 | 50/60 由子订单聚合推导；80 需全部子订单关闭 |
| 子订单 | `order_sub_status`：0 待分配 / 10 已分配 / 20 拣货中 / 30 待发货 / 40 已发货 / 50 已完成 / 60 已取消 | 取消需释放库存 |
| 包裹 | `order_package_status`：0 待打包 / 10 已打包 / 20 已交运 / 30 运输中 / 40 已签收 / 50 异常 | 异常需人工介入 |
| 发货单 | `order_shipment_status`：0 待发货 / 10 已发货 / 20 已签收 / 30 已退回 | — |

聚合规则：父订单状态**不手工维护**，由子订单状态机聚合事件重算（避免双写不一致）。

平台刊登状态与内部生命周期状态分离：`shop_channel_sku.status`（刊登）↛ `product_sku.lifecycle_status`（内部上架/停售），两者互不自动同步，只通过事件与规则表驱动（§9.5）。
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

表分两族，**语义不得混用**：

| 族 | 成员 | 删除语义 | `deleted` | delete 接口 |
|---|---|---|---|---|
| **主数据族** | `product_template` / `product_variant` / `product_sku` / `product_category` / `product_brand` / `product_sku_i18n` / `product_sku_image` / `product_sku_customs` / `shop_info` | 逻辑删除（`@TableLogic`） | 0/1 | 提供 |
| **区间/流水族** | `shop_channel_listing` / `shop_channel_sku` / `shop_channel_sku_price` / `product_sku_cost` / `product_sku_source` / `product_sku_bundle` / `product_sku_compliance`（有效期） / `order_*` | **只增不改不删**，失效靠 `effective_to` / `status` | 恒 0 | **不提供** |

关键取舍（与 yudao 惯例的差异，需在评审时明确）：

- 主数据族 UK **不含 `deleted`**（yudao 的 `uk(code, deleted)` 只能容忍一条已删记录，第二次删除即唯一键冲突）。不带 `deleted` 的代价是"逻辑删除后编码永久占用"——这恰好是 `sku_code` 永不复用（I-12）的物理保障，属预期行为。
- 区间族不继承 `@TableLogic` 语义的 delete 用法：DO 仍继承 `BaseDO`（获得审计列），但 Service 不暴露 `removeById`，且 DDL 的 UK 不含 `deleted`。
- 若某张表既要"删除"又要"复用编码"（例如 `product_attr_value`），则改用 `status` 停用而非删除。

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
  purchase_type    TINYINT       NOT NULL DEFAULT 1 COMMENT '字典 product_purchase_type',
  weight_g         INT           DEFAULT NULL,
  length_mm        DECIMAL(10,2) DEFAULT NULL,
  width_mm         DECIMAL(10,2) DEFAULT NULL,
  height_mm        DECIMAL(10,2) DEFAULT NULL,
  volume_mm3       BIGINT GENERATED ALWAYS AS (ROUND(length_mm * width_mm * height_mm)) STORED,
  standard_cost    DECIMAL(18,6) DEFAULT NULL COMMENT '采购成本基准，明细见 product_sku_cost',
  cost_currency    CHAR(3)       NOT NULL DEFAULT 'CNY',
  drafting_status  TINYINT       NOT NULL DEFAULT 0,
  compliance_status TINYINT      NOT NULL DEFAULT 0 COMMENT '汇总值，明细见 product_sku_compliance',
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
  cost_type      TINYINT       NOT NULL COMMENT '1 采购 2 头程 3 关税 4 包材 5 组装 6 其他',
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

-- ============ 19. 渠道价目（区间表） ============
CREATE TABLE shop_channel_sku_price (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT        NOT NULL DEFAULT 0,
  channel_sku_id BIGINT        NOT NULL,
  shop_id        BIGINT        NOT NULL,
  marketplace    VARCHAR(16)   NOT NULL DEFAULT '',
  currency       CHAR(3)       NOT NULL,
  list_price     DECIMAL(18,6) NOT NULL,
  sale_price     DECIMAL(18,6) DEFAULT NULL,
  min_price      DECIMAL(18,6) DEFAULT NULL,
  tax_inclusive  TINYINT       NOT NULL DEFAULT 0,
  tax_rate       DECIMAL(8,4)  DEFAULT NULL,
  effective_from DATETIME(3)   NOT NULL,
  effective_to   DATETIME(3)   NOT NULL DEFAULT '9999-12-31 23:59:59.000',
  creator        VARCHAR(64)   NOT NULL DEFAULT '',
  create_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)   NOT NULL DEFAULT '',
  update_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)        NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sku_ccy_open (channel_sku_id, currency, effective_to),
  KEY idx_lookup (shop_id, marketplace, currency, effective_from)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='渠道价目（多市场多币种）';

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
  pay_amount        DECIMAL(18,6) NOT NULL DEFAULT 0,
  settle_amount     DECIMAL(18,6) NOT NULL DEFAULT 0,
  tax_amount        DECIMAL(18,6) NOT NULL DEFAULT 0,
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
  currency          CHAR(3)       NOT NULL,
  fx_rate           DECIMAL(18,8) NOT NULL DEFAULT 1,
  settle_currency   CHAR(3)       NOT NULL DEFAULT 'CNY',
  unit_landed_cost  DECIMAL(18,6) DEFAULT NULL COMMENT '成交时落地成本（结算币种）',
  tax_amount        DECIMAL(18,6) DEFAULT NULL,
  tax_rate          DECIMAL(8,4)  DEFAULT NULL,
  order_lang        VARCHAR(10)   NOT NULL COMMENT '下单语言',
  fulfillment_mode  TINYINT       NOT NULL,
  sku_type          TINYINT       NOT NULL,
  bom_version       INT           DEFAULT NULL COMMENT '组合装 BOM 版本',
  product_version   INT           NOT NULL DEFAULT 0 COMMENT '成交时 product_sku.version',
  snapshot_json     JSON          NOT NULL COMMENT '其余快照明细（§6.4）',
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

-- ============ 27. 抓单异常池 ============
CREATE TABLE order_parse_exception (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id         BIGINT       NOT NULL DEFAULT 0,
  shop_id           BIGINT       NOT NULL,
  platform_order_no VARCHAR(64)  NOT NULL,
  raw_payload       JSON         NOT NULL,
  fail_type         TINYINT      NOT NULL COMMENT '1 解析失败 2 SKU 不存在 3 价格缺失 4 其他',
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
| `sql/mysql/cbe-dict.sql` | `system_dict_type` / `system_dict_data`：`product_template_lifecycle`、`product_variant_lifecycle`、`product_sku_lifecycle`、`product_sku_type`、`product_fulfillment_mode`、`product_purchase_type`、`product_cost_type`、`product_attr_type`、`product_compliance_status`、`product_cert_type`、`product_size_system`、`shop_listing_status`、`order_status`、`order_sub_status`、`order_package_status`、`order_shipment_status`、`order_split_reason`（共 17 类，取值见附录 B） |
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
`ChannelResolveRespDTO`：`{ ChannelKeyDTO key; Long productId; Long channelSkuId; String matchType; LocalDateTime matchedFrom; }`（`matchType`：SELLER_SKU / CHILD_ASIN / FNSKU / NONE）。

批量契约统一约束（技术 P1-9）：

| 约束 | 值 |
|---|---|
| 单次批量上限 | 500 条，超出由调用方分批（服务端 `@Size(max = 500)` 校验并返回参数错误） |
| 超时 | 读取类 500~800ms；解析类 800ms |
| 降级 | 解析失败/超时 → 进 `order_parse_exception`，**不猜、不按字符串规则硬解**、不阻塞其他订单 |
| 缓存 | 调用方本地 Caffeine 60s + 服务端 Redis 5min（§9.5） |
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
| `shop:channel_sku:map:{tenantId}:{shopId}:{sellerSku}` | `{productId, effectiveFrom}` | 5 min | `SHOP_CHANNEL_SKU_CHANGED` |
| `shop:fx:{tenantId}:{from}:{to}:{date}` | 汇率 | 24 h | 定时刷新 |

实现：Spring Cache + `TenantRedisCacheManager`（已内置租户隔离）；本地二级缓存（Caffeine，60s）仅用于 RPC 读路径，可通过配置开关关闭。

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
  "changedFields": ["weightG", "lengthMm", "lengthMm"],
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
| **一期** | product 域 L1/L2/L3 + 属性/多语言/尺码/成本/货源/关务/合规/组合装 + 4 个 RPC Api + outbox | 19 | 模块 api/server、`sql/mysql/cbe-product.sql`、`cbe-dict.sql`、`cbe-menu.sql`、单测 | 无（可独立验收） |
| **二期** | shop 域 店铺/Listing/映射/价目/汇率 + 4 个 RPC Api + 解析能力 | 5 | `cbe-module-shop-*`、`cbe-shop.sql`、网关路由、灰度元数据 | 一期 |
| **三期** | order 履约：四层结构、8 类拆单、四套状态机、快照、异常池、售后 | 8 | `cbe-module-order-*`、`cbe-order.sql`、履约页面 | 一期 + 二期 |

> **D5 默认：三期制。** 一期不依赖 L4 也能独立验收（主数据 + 快照契约），这是把风险前置拆分的核心理由。若业务要求"抓单必须同步上线"，则二期与一期合并，工期与联调复杂度上升（见 §11 D5 备选）。

### 10.2 一期工作分解

| 编号 | 工作 | 产物 |
|---|---|---|
| P1-1 | 建表脚本 + 字典 + 菜单 seed | `sql/mysql/cbe-product.sql` 等 3 个脚本 |
| P1-2 | 模块骨架（pom、包结构、启动类扫描、Swagger 分组） | 2 个 Maven 模块 |
| P1-3 | L1/L2：款式、维度定义、变体、属性、尺码、分类、品牌 | DO/Mapper/Service/Controller/VO/Convert |
| P1-4 | L3：SKU 主表、多语言、图片 | 同上 |
| P1-5 | 成本/货源（区间切换 + 乐观锁 + FOR UPDATE） | Service + 单测（并发切换） |
| P1-6 | 关务/合规（默认 + 国家覆盖、区间不重叠校验） | Service + 单测 |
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
| 二期 | 解析带成交时间正确回溯 | 集成测试：改绑后用 30 天前 `occurredAt` 解析得旧 `productId` |
| 二期 | 解析失败进异常池不猜 | 单测：未命中返回 NONE，调用方写入 `order_parse_exception` |
| 三期 | 8 类拆因各有一条用例 | 拆单引擎参数化测试 |
| 三期 | 父订单状态由子订单聚合 | 单测：子订单全发完 → 父订单 60；部分发 → 50 |
| 三期 | 快照字段完整（§6.4 清单） | JSON Schema 校验 `snapshot_json` + 独立列非空断言 |
| 三期 | 部分发货数量守恒 | 单测：`Σ shipment_item.qty <= order_item.qty`，超额抛异常 |

### 10.4 交付物清单

```
sql/mysql/
  cbe-product.sql      一期 19 张表
  cbe-shop.sql         二期 5 张表
  cbe-order.sql        三期 8 张表
  cbe-dict.sql         17 类字典（附录 B）
  cbe-menu.sql         菜单 + 权限码（§9.3）
docs/adr/              ADR-07~12 归档（D6 默认入库）
cbe-module-product-api / -server
cbe-module-shop-api / -server
cbe-module-order-api / -server
cbe-ui/src/api/{product,shop,order}/、src/views/{product,shop,order}/
```

> 仓库现状：无 `sql/` 目录，仅 `script/sharding`、`script/seata` 两个 demo 脚本；docker-compose 挂载的 `../../sql/mysql/ruoyi-vue-pro.sql` 亦缺失。建库脚本需随一期一并补齐，否则无法联调。

---

## 11. 决策点详述（D1~D7，均 ✅ 已确认（用户，2026-12-29））

> 本节保留每个决策点的**默认结论、备选方案、理由、影响、风险**，作为决策记录（ADR 式留痕）。7 个决策点均已由用户于 2026-12-29 确认按默认结论执行；备选方案不再作为实施选项，仅供后续复盘与变更评审参考。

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

## 附录 B：字典清单（`cbe-dict.sql`）

| 字典类型 | 取值 |
|---|---|
| `product_template_lifecycle` | 0 开发中 / 1 已定稿 / 2 停产 |
| `product_variant_lifecycle` | 0 开发中 / 1 可建 SKU / 2 停用 |
| `product_sku_lifecycle` | 0 草稿 / 1 待上架 / 2 在售 / 3 停售 / 4 淘汰 |
| `product_sku_type` | 1 备货 / 2 按单生产(POD) / 3 组合装 |
| `product_fulfillment_mode` | 1 FBA / 2 FBM / 3 3PL / 4 POD / 5 预售 |
| `product_purchase_type` | 1 备货采购 / 2 一件代发 / 3 自产 |
| `product_cost_type` | 1 采购 / 2 头程 / 3 关税 / 4 包材 / 5 组装 / 6 其他 |
| `product_attr_type` | 1 枚举 / 2 文本 / 3 数值 / 4 日期 |
| `product_compliance_status` | 0 待提交 / 1 已提交 / 2 生效 / 3 过期 / 4 拒绝 |
| `product_cert_type` | CE / FCC / PSE / CPC / MSDS / UL / RoHS |
| `product_size_system` | US / EU / UK / JP / CN / universal |
| `shop_listing_status` | 0 草稿 / 1 在售 / 2 停售 / 3 被平台下架 |
| `order_status` | 0 待付款 / 10 已付款 / 20 待拆分 / 30 已拆分 / 40 履约中 / 50 部分发货 / 60 已发货 / 70 已完成 / 80 已关闭 / 90 退款 |
| `order_sub_status` | 0 待分配 / 10 已分配 / 20 拣货中 / 30 待发货 / 40 已发货 / 50 已完成 / 60 已取消 |
| `order_package_status` | 0 待打包 / 10 已打包 / 20 已交运 / 30 运输中 / 40 已签收 / 50 异常 |
| `order_shipment_status` | 0 待发货 / 10 已发货 / 20 已签收 / 30 已退回 |
| `order_split_reason` | OUT_OF_STOCK / MULTI_WAREHOUSE / BUNDLE_SPLIT / CUSTOMS_SPLIT / PARTIAL_SHIP / AFTER_SALE / PRESALE_DELAY |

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

命名规范：表名 `模块_聚合`（下划线小写）；字段 `snake_case`；DO 类 `XxxDO`；VO 分 `XxxSaveReqVO` / `XxxPageReqVO` / `XxxRespVO`；Mapper `XxxMapper`；转换 `XxxConvert`；RPC 接口 `XxxApi` + 实现 `XxxApiImpl`。

---

## 决策确认记录（D1~D7 已确认，2026-12-29）

| 编号 | 决策点 | 默认结论 | 确认结果 |
|---|---|---|---|
| D1 | 产品库是否按租户隔离 | 按租户隔离 | ✅ 已确认（用户，2026-12-29） |
| D2 | 店铺是否等于租户 | 租户 ⊃ 多店铺 | ✅ 已确认（用户，2026-12-29） |
| D3 | 换货源/采购类型是否新建 L3 | 不新建（仅"库存不可互换"时新建） | ✅ 已确认（用户，2026-12-29） |
| D4 | 成本是否本期自建 | 本期自建版本表 | ✅ 已确认（用户，2026-12-29） |
| D5 | shop / order 是否本期范围 | 三期划分，本期只交付设计 | ✅ 已确认（用户，2026-12-29） |
| D6 | ADR 是否入库 | 入库，并以 §1 不变量作先行判据 | ✅ 已确认（用户，2026-12-29） |
| D7 | 表前缀 | `product_` / `shop_` / `order_` | ✅ 已确认（用户，2026-12-29） |

**结论**：本文档（v2.1）为**定稿版**，可进入一期开发。实施顺序沿用 §10：建表脚本 → 模块骨架 → L1~L3 → RPC Api → outbox → 前端页面。

**变更控制**：定稿后如需改动上述任一决策，须走变更评审（说明触发原因、影响面、迁移方案），并同步升版本文档至 v2.2+，不得在实现中静默偏离。



