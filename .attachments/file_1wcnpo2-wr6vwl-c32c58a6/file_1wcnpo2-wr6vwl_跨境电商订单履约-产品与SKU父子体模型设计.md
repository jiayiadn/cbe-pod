# 跨境电商订单履约系统：产品 / SKU / 父体 / 子体 模型设计

> 生成日期：2026-12-28　适用工程：CBE 重构（`D:\cbe-pod`）与 SOP 老工程（`D:\sop\sop-develop`）迁移
> 对齐：ADR-07（产品域独立双模块）、ADR-08（主数据四层）、ADR-09（渠道标识主权归 shop）、ADR-10（工厂维度外置）、ADR-11（变更事件形态）、ADR-12（3~4 个能力型 Api）
> 平台规则核查日期 2026-12-28；动手前需复核平台最新公告。本稿由 AI 辅助生成，规则与数据需人工复核后落地。

---

## 一、结论先行

1. **先把"父体/子体"的两套含义拆开，这是整个设计的分水岭。**
   - **内部父体/子体**：老工程 `product_matrix`（父体＝款式模板）与 `product_matrix_child`（子体＝变体），属于**产品定义域**，对应新四层的 L1 / L2。
   - **平台父体/子体**：Amazon Parent ASIN / Child ASIN、parent SKU / seller SKU，属于**渠道刊登分组**，对应 L4，主权归 `shop`（ADR-09）。
   - 两套概念同名不同物，混成一张父子表是最常见的建模事故。

2. **父体与子体都不做 SKU、都不做库存、都不做履约单位。** 唯一可被订单行、库存、拣货、发货、报关、成本、利润、定制参数引用的是 **L3 交易实例（内部 productId + 内部 sku_code）**。父体信息只作为展示/回溯字段进订单快照，不参与任何计算。

3. **L2 → L3 一对多，L3 → L4 一对多。** 这两个一对多是模型的关键：同一变体可有多个交易实例（不同货源/采购类型/制图版本），同一实例可在多店铺、多平台、多个父体下刊登。因此任何"一个父体或一个 SKU 字符串就能定死实物"的假设都不成立。

4. **层间只以 id 逐级下行，不复制父级字段；平台标识绝不回灌 product；唯一允许快照的位置是订单行与履约单据。** 与 ADR-08 §3.3 完全一致。

---

## 二、判据：为什么父子关系不能进主数据

亚马逊官方口径（核查 2026-12-28，Seller Central "创建和管理商品变体"、"商品变体概览"、"Variation relationship FAQ"）：

| 事实 | 对建模的约束 |
|---|---|
| 父 ASIN 是虚拟、不可购买的 ASIN，**无库存、无价格、无数量、无报价详情、无 UPC/EAN**，仅作容器 | 父体不能是库存单位、定价单位、成本单位、报关单位 |
| 每个子变体必须有**唯一 Seller SKU** 与唯一商品编码 | 平台侧可挂靠的最小粒度是 Child，不是 Parent |
| 父子关系靠 **SKU 字段 + 父 SKU 字段**建立，用库存模板维护 | 父子关系是"刊登配置数据"，不是产品固有属性 |
| **Variation theme 创建后不可更改**；非变体属性（品牌、商品类型、款式、型号名）全族必须一致 | 主题/分组变更＝新建父体 + 新映射，不能改主数据主键 |
| 平台保留移除不合规变体系列/子 ASIN 的权利；子 ASIN 超 4000 不展示 | 父子关系可被平台单方面拆散，属于不稳定外部关系 |
| 只有制造商创建的多件装才可作变体；功能不同的商品不得同族 | 捆绑/组合装必须另建实体，不能塞进变体层级 |

结论：**平台父子关系会随刊登策略变化、随店铺生命周期消亡、可被平台单方面改掉**，把它做成产品主键或履约单位，等于把最不稳定的外部数据钉在领域模型中心。ADR-09 的归属判据（谁写入、谁负责变更、随谁的生命周期消亡）已经给出同样的答案。

---

## 三、四层实体设计

### 3.1 分层总览

| 层 | 实体 | 建议表 | 写入方 | 变更频率 | 履约可用 | 事件 Tag |
|---|---|---|---|---|---|---|
| L1 | 款式模板（内部父体） | `pdm_template` | 产品/设计定义侧 | 低 | 否 | `PRODUCT_TEMPLATE_CHANGED` |
| L2 | 变体（内部子体） | `pdm_variant` + `pdm_variant_attr` | 产品开发侧 | 中 | 否 | `PRODUCT_VARIANT_CHANGED` |
| L3 | 交易实例（产品/SKU） | `pdm_sku` | 运营侧 | 高 | **是，唯一** | `PRODUCT_CREATED`、`COST_CHANGED`、`WEIGHT_CHANGED`、`PURCHASE_TYPE_CHANGED`、`OFF_SHELF` |
| L4 | 渠道标识（平台父体/子体） | `som_channel_listing` + `som_channel_sku` | `shop` 渠道适配侧 | 高 | 否 | `shop` 域自行定义 |

L1~L3 主权归 `product`（`pdm_` 表族按层分组）；L4 主权归 `shop`。产品域对外只有 `ProductApi` / `ProductVariantApi` 等 3~4 个能力型 Api（ADR-12）。

### 3.2 L1 款式模板（内部父体）

承载"一类产品是什么"，对应旧 `product_matrix`。

```
pdm_template
  id                  BIGINT PK          -- 内部发放，不暴露平台标识
  template_code       VARCHAR(64)  UK    -- 款式编码，业务唯一
  main_sku            VARCHAR(64)       -- 主 SKU（定义用，不是可售 SKU）
  category_id         BIGINT            -- 分类引用
  brand_id            BIGINT            -- 品牌/非变体属性定义
  declare_name        VARCHAR(255)      -- 申报名
  hs_code_ref         BIGINT            -- 申报/HS 编码引用
  sds_code            VARCHAR(64)       -- SDS 编码
  lifecycle_status    TINYINT           -- 款式开发/生命周期状态（非刊登状态）
  version             INT
  ...
pdm_template_diy_attr   -- DIY 属性定义，独立关联表，禁止大 JSON 扩展字段
  (template_id, attr_key, attr_type, required, sort)
```

**唯一键**：`template_code`。**不放**：价格、库存、重量、图片、店铺、平台 ID、刊登状态。

### 3.3 L2 变体（内部子体）

承载"款式下的具体规格组合"，对应旧 `product_matrix_child`。

```
pdm_variant
  id                  BIGINT PK
  template_id         BIGINT  FK -> pdm_template.id   -- 只下行 id
  variant_code        VARCHAR(64) UK
  cost_ref            BIGINT        -- 成本定义引用（值归 production/财务侧）
  package_ref         BIGINT        -- 包装/包材引用
  capacity_ref        BIGINT        -- 产能引用
  lifecycle_status    TINYINT
  version             INT
pdm_variant_attr       -- 变体维度外置：扩展维度＝加表不改主表
  (variant_id, attr_key, attr_value)    -- 颜色 / 尺寸 / 工艺
  UK (variant_id, attr_key)
UNIQUE (template_id, attr_hash)         -- 防重复组合
```

**只放款式配置与成本/产能/包材引用**，不放可售价格、库存、重量、图片、货源、采购类型。变体维度必须是独立关联表（方案 §3.4 明确禁止塞进 JSON 大字段），因为尺寸/颜色要参与筛选、报表、匹配与刊登属性映射。

### 3.4 L3 交易实例（产品 / SKU）—— 唯一履约单位

承载"能定价、能下单、能发货的最小单元"，对应旧 `product`。

```
pdm_sku
  id                  BIGINT PK        -- productId，下游唯一认可的产品标识
  variant_id          BIGINT FK -> pdm_variant.id
  sku_code            VARCHAR(64) UK   -- 内部 SKU 编码，全局唯一、永不复用
  price_baseline      DECIMAL(14,4)    -- 价格基准
  currency            CHAR(3)
  weight_g            INT
  dim_mm              VARCHAR(32)      -- 或独立列长宽高，参与物流计费
  image_ref           BIGINT           -- 素材引用（实体归 design）
  drafting_status     TINYINT          -- 制图/草稿状态属 L3
  source_ref          BIGINT           -- 货源引用
  purchase_type       TINYINT          -- 采购类型
  compliance_status   TINYINT
  lifecycle_status    TINYINT          -- 上架/停售是内部状态，非平台刊登状态
  version             INT
pdm_sku_bundle        -- 组合装/多件装成分，不进变体层级
  (sku_id, component_sku_id, qty)
```

**判据**：`sku_code` 永不复用、永不按字符串规则编码平台信息、不因改价/改图/换货源而换 ID。**L2 → L3 一对多**：同一变体可因货源、采购类型、制图版本、定制策略产生多个实例。

### 3.5 L4 渠道标识（平台父体 / 子体），主权归 `shop`

```
som_channel_listing                  -- 平台父体 / 变体系列
  id                  BIGINT PK
  shop_id             BIGINT
  platform            VARCHAR(32)
  parent_sku          VARCHAR(64)      -- 平台 parent SKU（刊登用）
  parent_asin         VARCHAR(32)      -- 虚拟不可售，仅作关联键
  variation_theme     VARCHAR(64)      -- 创建后平台侧不可改
  non_varying_snapshot JSON           -- 品牌/商品类型/款式/型号名（本层自己的配置数据）
  status              TINYINT
  effective_from / effective_to DATETIME
  UK (shop_id, platform, parent_sku)

som_channel_sku                      -- 平台子体 ↔ 内部 SKU 映射
  id                  BIGINT PK
  listing_id          BIGINT FK -> som_channel_listing.id
  product_id          BIGINT           -- 只存 L3 的 productId，不落平台 ID 到 pdm_ 表
  seller_sku          VARCHAR(64)      -- MSKU，抓单主要标识
  child_asin          VARCHAR(32)
  fnsku               VARCHAR(32)      -- FBA 标签码，仅 FBA 履约标签使用
  status              TINYINT          -- 刊登状态，不回灌 product
  effective_from / effective_to DATETIME
  UK (shop_id, seller_sku, effective_from)
  IDX (shop_id, platform, child_asin)
```

**四类标识各归其位**：`parent_sku`/`parent_asin` 是刊登容器，`seller_sku` 是卖家自定义渠道 SKU，`child_asin` 是平台分配的商品标识，`fnsku` 是 FBA 贴标码。任何一个都不得覆盖或写进 `pdm_sku`。

**历史映射必须保留、不物理删除**（ADR-09 明确）：产品下架后历史映射仍是抓单去重、对账、售后归因的依据。失效用 `effective_to` + `status`，不做 delete。

---

## 四、订单履约链路怎么用它

```
抓单报文 (platform, shop_id, seller_sku / child_asin / fnsku)
   ↓ ① shop 渠道标识解析契约（批量 + 缓存，带订单成交时间做有效区间匹配）
productId (L3)
   ↓ ② ProductApi 批量取实例快照
ord_order_item : product_id + sku_snapshot（价格/重量/图/定制参数/version）
   ↓ ③ 库存占用 → 拣货 → 发货 → 报关 → 成本 → 利润 → 售后
全程只认 productId 与快照；父体信息仅作展示/回溯字段，不回写主数据
```

规则：
- ① 解析失败进异常池，**不猜、不用 SKU 字符串截取规则硬解内部编码**（抓单最典型的脏数据源）。
- ② 快照是 ADR-08 允许的唯一冗余位置，不可回写主数据；订单成交时刻的价格、重量、定制参数以快照为准。
- ③ 父体拆并、ASIN 变更、变体主题调整、Listing 上下架只写 L4；因历史映射保留，老订单始终可解析。
- 展示模板属性走批量契约或读模型，不靠字段冗余偷懒（ADR-08 后果条款）。
- 跨模块写一致性不用分布式事务；只有 SKU 存在性校验、渠道标识解析这类"需要立即拿结果"的判断走同步契约（ADR-11/方案 §四）。

---

## 五、边界场景处理表

| 场景 | 处理 |
|---|---|
| 同一 SKU 在多店铺/多平台刊登 | L4 多行映射，L3 一行不动（"换平台不动实例"） |
| 同一 SKU 被重新挂到另一个父体 | L4 新增有效区间，旧记录置 `effective_to`，不删不改 L3 |
| 平台 variation theme 需调整 | 官方规则不可改 → 新建父体 + 新映射，老映射留历史 |
| 捆绑/组合装/多件装 | 新建独立 L3 实例 + `pdm_sku_bundle` 成分表；平台侧多件装合规性另判，不作变体维度 |
| 同款不同工厂/工艺/包材 | 维度关联表或 `production` 侧维度配置（ADR-10），L3 只存引用 id |
| POD 定制参数 | 属订单行快照，不是变体维度；变体维度只放可预先穷举的规格 |
| 平台下架/删 Listing | 只改 L4 状态，L3 不删；历史映射必须保留 |
| 父体拆族/子 ASIN 被平台移除 | L4 事件驱动修复，订单/库存零改动 |
| 补货点、安全库存、头程/海外仓备货 | 全部按 L3 `productId` 维度算，父体不参与库存周转与履约时效（L2/L3 段位口径） |

---

## 六、明确否决的反模式

1. 用 Parent ASIN / parent SKU 当 SPU、产品主键或订单行引用。
2. 在父体表存库存、价格、可发数量、重量、报关要素（平台本身也禁止父商品有价格/数量）。
3. 把 `seller_sku` / `asin` / `fnsku` 落在 `pdm_sku` 主表，哪怕"只加一个字段方便查"。
4. 把变体维度塞进一个大 JSON 扩展字段（方案 §3.4 已禁：涉及筛选、报表、匹配的属性必须独立列或独立关联表）。
5. L3 复制 L1/L2 字段做宽表——用批量契约或读模型。
6. 抓单按 SKU 字符串编码规则硬解析内部产品。
7. 用父子层级充当履约 BOM；BOM 只走 `pdm_sku_bundle`。
8. 压成两层 SPU/SKU 平铺（ADR-08 已否决：改价会牵动变体、加变体会牵动模板）。

---

## 七、验收清单（对齐 ADR 验证条款）

- [ ] 依赖树中只有 `product-api` 被其他模块引用；`product-server` 不与其他业务 `-server` 交叉依赖。
- [ ] `product` 的契约与 `pdm_` 表中不出现任何平台标识字段。
- [ ] 任一 L3 变更不产生 L1/L2 写操作；任一 L4 新增/失效不产生 L1~L3 写操作。
- [ ] 三条演进自由度：加变体不动模板、改价不动变体、换平台不动实例。
- [ ] 抓单解析统一经 `shop` 能力，批量且可缓存；已下架产品的历史订单仍解析成功。
- [ ] 事件带变更字段集 + 版本号，消费方可按字段订阅与短路（ADR-11）。
- [ ] 订单行/履约单存在成交时刻实例快照，且无任何回写主数据路径。
- [ ] 迁移期按 L1 → L2 → L3 顺序灌入并校验引用完整性；L4 历史映射同期迁移（范围需单独拍板）。

---

## 八、关键假设清单

| 序号 | 假设内容 | 来源 | 可否否决 |
|---|---|---|---|
| 1 | 主攻平台以亚马逊（含 FBA）为主，其他平台按 L4 适配层扩展 | [默认] | 可 |
| 2 | 业务含 POD 定制，定制参数不入变体维度 | [默认，据 CBE POD 定位] | 可 |
| 3 | 沿用已定稿 ADR-07~12 与《CBE重构-产品域完整方案》四层主数据 | [工程现状] | 可 |
| 4 | 平台变体规则以 2026-12-28 核查口径为准，落地前需复核最新公告 | [联网核验] | 需复核 |
| 5 | 表名为建议值（`pdm_` / `som_` 表族），最终以 ADR-06 表前缀与工具链约定为准 | [默认] | 可 |
