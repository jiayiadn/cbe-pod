# 技术评审：产品 / SKU / 父子体模型设计

> 评审对象：`跨境电商订单履约-产品与SKU父子体模型设计.md`（2026-12-28 稿）
> 评审人：系统架构师　　评审日期：2026-12-29
> 评审基线：仓库 `cbe-pod`（分支 `trae/agent-2cf5d4046164a832`，Spring Boot 3.5.16 / MyBatis-Plus 3.5.18.1 / JDK 17）

---

## 0. 结论

**需调整。**

领域判断正确、可以作为目标态蓝图；但当前稿是"领域模型论述"，还不是"可施工的设计"，存在 6 项 P0 阻断，按现稿开工会出现建表即报错、权限越权、前端无法并行、验收无法执行。

- 值得保留的硬核判断（评审通过）：父体不是履约单位、L3 是唯一履约单位、平台标识不回灌、L4 历史映射只增不删、否决大 JSON 扩展、否决用父子层级当 BOM、否决压成两层 SPU/SKU。
- 必须返工的部分（评审不通过）：多租户与数据权限、L4 表结构的键定义、价格与成本模型、事件原子性、交付物（DDL / 权限码 / 接口清单 / 事件 schema）、ADR 依据可核验性。

---

## 1. 与 cbe-pod 现有架构的契合度核对

| 维度 | 设计稿写法 | 仓库实际（证据） | 判定 |
|---|---|---|---|
| 模块形态 | `product` 域，`product-api` + `product-server` | `cbe-module-system`、`cbe-module-infra` 均为 api + server 双层，目录 `controller/service/dal/dataobject+mysql` | 契合 |
| 模块占位 | 新建 product 模块 | `cbe-server/pom.xml` 已注释预留 `cbe-module-product-server`（在"商城相关模块"注释块内）；根 `pom.xml` 无 product，仅有 `cbe-module-mall` 注释 | 契合，需从注释块移到主模块区 |
| 网关路由 | `/admin-api` + 服务名 | `cbe-gateway/src/main/resources/application.yaml` 已有 `product-admin-api: /admin-api/product/** → grayLb://product-server`，及 `/app-api/product/**` | 契合，零冲突 |
| 表前缀 | `pdm_` / `som_` | 现有 `system_`、`infra_`（模块名前缀） | 建议改 `product_`（见 P2-1） |
| 多租户 | 全文未出现"租户" | `cbe.tenant.enable: true`；`TenantDatabaseInterceptor.computeIgnoreTable()`：DO 继承 `TenantBaseDO` → 走租户过滤；DO 加 `@TenantIgnore` → 忽略；其余 → 走租户过滤 | **不契合（P0-1）** |
| 数据权限 | 未提及负责人/部门 | `DeptDataPermissionRule` 需按表注册 `dept_id` / `user_id` 列（`DeptDataPermissionRuleCustomizer`），不注册即无隔离 | **不契合（P0-2）** |
| 逻辑删除 | "不物理删除"，用 `status` + `effective_to` | `BaseDO` 自带 `@TableLogic Boolean deleted`，CRUD 默认生成 delete 接口 | 冲突（P1-2） |
| 乐观锁 | `version INT` | `OptimisticLockerInnerInterceptor` 已启用（`CbeMybatisAutoConfiguration`），DO 加 `@Version` 即生效 | 契合，需补批量场景说明 |
| `/admin-api` 契约 | 仅写"接口契约"一句 | `WebProperties.adminApi = new Api("/admin-api", "**.controller.admin.**")`，前缀由框架按包路径自动加；`cbe-ui/.env.*` 的 `VITE_API_URL=/admin-api` | 部分契合（缺包路径、权限码、VO） |
| 能力型 Api | "3~4 个能力型 Api" | api 模块形态为：接口 `@FeignClient(name = ApiConstants.NAME)` + `XxxApiImpl`（`@RestController implements`）+ `dto` 包 + 模块 `ErrorCodeConstants`，前缀 `/rpc-api/{module}`（`RpcConstants`） | 部分契合（缺签名/DTO/错误码） |
| 事件 | Tag 名 + 变更字段集 + 版本号 | `cbe-spring-boot-starter-mq` 仅 Redis pub/sub、Redis Stream（带 pending 重投）、RabbitMQ；**无 outbox / 事务消息** | 缺原子性方案（P1-8） |
| 缓存 | "批量 + 缓存"，无 key | `TenantRedisCacheManager` 已支持租户隔离 cache key | 缺设计（P1-9） |
| 补偿/定时 | 未提 | `cbe-spring-boot-starter-job` = XXL-Job | 缺补偿作业（P1-8） |
| 建表脚本 | 未提 | 仓库**无 `sql/` 目录**，仅 `script/sharding/sql/mysql/demo_sharding_order.sql`、`script/seata/sql/mysql/demo_seata.sql` 两个 demo | **不契合（P0-5）** |
| ADR 依据 | 对齐 ADR-06~12 与《CBE重构-产品域完整方案》 | `grep ADR-0/ADR-1` 全仓仅命中本附件；无任何 ADR 文档 | **验收不可执行（P0-6）** |

---

## 2. 问题清单

### P0 阻断项（必须改完才能开工）

**P0-1 多租户缺失，按现稿建表会直接抛 SQL 异常**
仓库默认 `cbe.tenant.enable=true`。`TenantDatabaseInterceptor` 对"没有 `@TenantIgnore` 且不继承 `TenantBaseDO`"的表会**主动拼接 `tenant_id = ?` 条件**。设计稿 8 张表无一张有 `tenant_id`，也没说明是否需要租户隔离，结果二选一都错：
- DO 默认继承 `BaseDO` → SQL 报 `Unknown column 'tenant_id'`；
- DO 加 `@TenantIgnore` → 所有租户共享产品主数据（跨租户越权读，且静默无报错）。

且唯一键 `sku_code UK` / `template_code UK` 是全局唯一，加了租户后必须改为 `(tenant_id, sku_code)`，否则不同租户无法使用相同编码。**这是必须先拍板的业务决策**（见第 5 节）。

**P0-2 数据权限完全未设计**
产品/SKU/店铺映射是多运营组协作的典型场景，必然需要"按部门或负责人"隔离。框架不会自动给新表加规则，必须在 `DeptDataPermissionRuleCustomizer` 里注册 `addDeptColumn(DO.class, "dept_id")` / `addUserColumn(DO.class, "owner_user_id")` 才生效。设计稿没有 `dept_id` / `owner_user_id` 字段，等于后续无法接入数据权限，只能靠业务代码手写 `where`。

**P0-3 `som_channel_sku` 的唯一键/索引引用了表中不存在的列**
设计稿该表列：`id, listing_id, product_id, seller_sku, child_asin, fnsku, status, effective_from/to`；却写 `UK (shop_id, seller_sku, effective_from)`、`IDX (shop_id, platform, child_asin)`。`shop_id`、`platform` 均不在该表。而抓单解析的主路径正是 `(shop_id, seller_sku, 成交时间)`，缺列等于热路径只能 join `som_channel_listing`，批量 500 行必然 N+1。

**P0-4 `pdm_variant` 的唯一键引用了未定义字段**
`UNIQUE (template_id, attr_hash)` 中的 `attr_hash` 在该表字段列表里根本没有。要么补列并定义维护方（变体属性写入时按 `attr_key` 排序后做 SHA-256），要么放弃该约束。

**P0-5 交付物缺 DDL、字典、菜单与权限标识**
仓库无 `sql/` 目录，`cbe-server` 也没有初始化脚本。文档给了 8 张表却没给一份可执行 DDL（字符集/排序规则/列长度/索引），也没给字典（`lifecycle_status`、`purchase_type`、刊登状态）与菜单权限码（`product:sku:create` 等）。结果：后端建库靠手敲、`cbe-ui` 无法出现菜单、前后端无法联调。

**P0-6 验收条款不可执行**
第七节 8 条验收全部以 ADR 条款为判据，但仓库内不存在任何 ADR 文档，`《CBE重构-产品域完整方案》` 也不在仓库。验收人无法判定"是否与 ADR-08 §3.3 一致"。

### P1 高优先级（影响正确性，后期返工成本高）

**P1-1 "有效区间"缺唯一性约束，必然出现重叠区间**
`UK (shop_id, seller_sku, effective_from)` 只能防"同一时刻重复插入"，不能防"两个区间重叠"（并发改映射、补录历史时必然发生）。一旦重叠，按成交时间解析会命中两行 → 抓单错配到错误 productId，且事后难以发现。MySQL 无 partial unique index，需用哨兵值方案（见 3.1）。另外 `effective_from DATETIME` 秒级精度，同秒两次变更会撞 UK，应改 `DATETIME(3)`。

**P1-2 逻辑删除 × 有效区间 × 刊登状态三套语义互相打架**
`BaseDO` 自带 `@TableLogic deleted`，文档又规定 `status` + `effective_to` + "禁止物理删除"。三者并存时：CRUD 默认生成 delete 接口 → 被误用后 `deleted=1`，数据从所有查询消失，破坏"历史映射必须保留"；若 UK 按 yudao 惯例带上 `deleted`，则只能容忍一条已删记录，第二次逻辑删除直接唯一键冲突。必须明确：`som_channel_sku` 不允许逻辑删除，且不生成 delete 接口。

**P1-3 价格模型缺失，是最大的扩展性缺口**
- L3 只有 `price_baseline DECIMAL(14,4)` + 单一 `currency CHAR(3)`；
- L4 `som_channel_sku` **完全没有价格字段**（而 Amazon 官方规则恰恰是"父体无价格、子体有价格"）。

实际业务里同一 L3 在美国站 USD、日本站 JPY、德国站 EUR 各有售价、促销价、划线价，现模型无处安放，上线即改造。另 `DECIMAL(14,4)` 不足以承载汇率换算（需 6 位小数），`price_baseline` 语义也未定义（成本价？吊牌价？基准售价？）。

**P1-4 成本只有 `cost_ref BIGINT`，无法满足历史订单利润核算**
利润必须按"成交时点成本"计算。只存一个引用 id 无法回溯历史值，也没有目标表（文档推给"production/财务侧"，仓库无这两个模块）。成本必须是"版本表 + 生效区间"，或至少把关键成本字段快照进订单行。

**P1-5 `dim_mm VARCHAR(32)` 把长宽高塞字符串**
体积重（L×W×H/6000）、按尺寸分档报价、按体积聚合报表都无法在 SQL 层完成。文档自己写了"或独立列长宽高，参与物流计费"，把二选一留给开发就是埋坑，必须定死为独立数值列。

**P1-6 8 个悬空引用，无一张目标表**
`category_id`、`brand_id`、`hs_code_ref`、`sds_code`、`cost_ref`、`package_ref`、`capacity_ref`、`image_ref`、`source_ref` —— 分类/品牌/HS/成本/包材/产能/素材/货源全部未定义，也未说明本期是否建设。文档声称"对应旧 `product` / `product_matrix`"，迁移字段映射表也没有。

**P1-7 L2→L3 一对多的理由与自身判据自相矛盾（概念级问题）**
§3.4 判据写明"`sku_code` 永不复用、**不因改价/改图/换货源而换 ID**"；但同段与 §3.1 又用"不同货源、采购类型、制图版本、定制策略"解释 L2→L3 一对多。两种说法互斥：若换货源要新建 L3，则"换货源不换 ID"不成立；若换货源是改字段，则 L3 与变更事件 / 订单连续性怎么保证没说清。这个歧义直接决定"库存归谁、历史订单挂哪个实例、改货源后补货点是否清零"，必须先定。

**P1-8 事件无原子性方案，会丢事件**
框架 `RedisMQTemplate.send()` 是"立即发送"，不挂事务。本地事务回滚时事件已发出（下游读到不存在的 SKU）；事务提交后进程崩溃则事件永久丢失（下游定价/库存不更新）。文档说"跨模块不用分布式事务"，但没回答"本地事务 + 事件"如何原子。必须补 outbox 或至少 `TransactionSynchronization.afterCommit` + 失败重投。

**P1-9 A 批量契约没有边界定义**
"批量 + 缓存"缺：单次批量上限、超时、失败降级、缓存 key/TTL/失效触发点、异常池落地。抓单高峰期用同步 Feign（`/rpc-api`）且无上限，product 服务抖动会直接拖垮抓单链路。

**P1-10 `pdm_sku_bundle` 约束缺失**
`(sku_id, component_sku_id, qty)` 无 UK（可重复成分）、无自引用/循环校验（A←B←A 会让拣货展开死循环）。且组合装与单品同表却没有 `sku_type` 字段，库存扣减、拣货展开、报关单位三种规则无法分流；`variant_id` 若为 NOT NULL，组合装无法挂靠任何变体。

**P1-11 EAV 属性能否高效筛选没给方案**
文档禁大 JSON 的理由是"要参与筛选/报表/匹配"，但 `pdm_variant_attr (variant_id, attr_key, attr_value)` 只给了 UK，没给 `IDX (attr_key, attr_value)`；且 `attr_value` 统一字符串 → 尺寸区间筛选退化为字符串比较（"9cm" > "10cm"），数值/枚举/日期类型需 `value_type` + `value_num`/`value_date` 分列，否则筛选是错的。

**P1-12 状态枚举与状态机缺失**
L1 开发状态、L3 上架/停售、L4 刊登状态三者迁移规则没写（L4 全部 listing 下架后 L3 是否自动停售？），也没给字典编码（仓库有 `system_dict_type` / `DictTypeConstants` 机制），前端下拉无从对接。

### P2 优化项

- **P2-1 表前缀**：建议 `product_` 与模块名、路由 `/admin-api/product`、服务名 `product-server` 保持一致；`pdm_`/`som_` 引入两套新词根，收益不明确。若 ADR-06 确有前缀约定，请把 ADR 原文入库。
- **P2-2 归档策略**：`som_channel_sku` 只增不删，长期增速取决于店铺数 × MSKU 数 × 换绑次数，需定义归档/冷表策略。
- **P2-3 索引**：`pdm_sku` 需 `idx(variant_id)`、`idx(tenant_id, lifecycle_status)`；`som_channel_sku` 需 `idx(product_id)` 支持"某 SKU 当前挂在哪些店"。
- **P2-4 批量写并发**：批量改价/改状态逐行乐观锁会大量失败重试，需明确批量场景改用 `SELECT ... FOR UPDATE`（框架有 `ForUpdateInnerInterceptor`）或分段提交。
- **P2-5 灰度路由**：`grayLb://product-server` 是既有约定，新模块上线需同步灰度元数据，否则灰度链路缺配置。

---

## 3. 改进建议（可直接落地）

### 3.1 L4 表结构调整（修 P0-3 / P1-1 / P1-2）

```sql
CREATE TABLE som_channel_sku (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  tenant_id      BIGINT       NOT NULL DEFAULT 0   COMMENT '租户（店铺所属）',
  listing_id     BIGINT       NOT NULL             COMMENT '父体/系列',
  shop_id        BIGINT       NOT NULL             COMMENT '冗余：解析热路径必需，写入时与 listing 校验一致',
  platform       VARCHAR(32)  NOT NULL             COMMENT '冗余：同上',
  product_id     BIGINT       NOT NULL             COMMENT 'L3 productId，唯一允许的跨域引用',
  seller_sku     VARCHAR(64)  NOT NULL             COMMENT 'MSKU',
  child_asin     VARCHAR(32)  DEFAULT NULL,
  fnsku          VARCHAR(32)  DEFAULT NULL,
  status         TINYINT      NOT NULL DEFAULT 0   COMMENT '刊登状态，不回灌 L3',
  effective_from DATETIME(3)  NOT NULL,
  effective_to   DATETIME(3)  NOT NULL DEFAULT '9999-12-31 23:59:59.000'
                 COMMENT '未失效用哨兵值；配合 UK 保证同一 MSKU 至多一条有效记录',
  creator        VARCHAR(64)  DEFAULT '',
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updater        VARCHAR(64)  DEFAULT '',
  update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted        BIT(1)       NOT NULL DEFAULT b'0',
  PRIMARY KEY (id),
  UNIQUE KEY uk_shop_sku_open (shop_id, seller_sku, effective_to),
  KEY idx_shop_sku_from (shop_id, seller_sku, effective_from),
  KEY idx_shop_asin (shop_id, platform, child_asin),
  KEY idx_product (product_id)
) COMMENT='渠道子体映射：只增不改，不物理删除，不提供 delete 接口';
```

要点：
1. `effective_to` 用哨兵 `9999-12-31` 而非 NULL —— MySQL UK 对 NULL 不去重，用 NULL 等于放弃约束；
2. `uk_shop_sku_open (shop_id, seller_sku, effective_to)` 天然保证"同一 MSKU 只有一条未失效"，改绑时先 UPDATE 旧行 `effective_to=now`，再 INSERT 新行，两条语句放同一事务；
3. 冗余 `shop_id` / `platform` 的代价：listing 不允许跨 shop 迁移（本身也不该允许），需在文档写明该不变量；
4. 该表**禁止**调用逻辑删除，Service 不暴露 delete，`deleted` 恒为 0（用于满足 `BaseDO` 与审计规范）。

`pdm_sku` 的尺寸与价格：

```sql
  length_mm  DECIMAL(10,2) DEFAULT NULL,
  width_mm   DECIMAL(10,2) DEFAULT NULL,
  height_mm  DECIMAL(10,2) DEFAULT NULL,
  volume_mm3 BIGINT GENERATED ALWAYS AS
             (ROUND(length_mm * width_mm * height_mm)) STORED COMMENT '体积重计算用',
  base_price DECIMAL(18,6) DEFAULT NULL COMMENT '内部基准价（CNY）',
  base_currency CHAR(3) NOT NULL DEFAULT 'CNY',
  UNIQUE KEY uk_tenant_sku (tenant_id, sku_code)
```

渠道售价单独成表，避免"单 SKU 单价格"：

```sql
CREATE TABLE som_channel_sku_price (
  id, tenant_id, channel_sku_id BIGINT NOT NULL, currency CHAR(3),
  list_price DECIMAL(18,6), sale_price DECIMAL(18,6), min_price DECIMAL(18,6),
  effective_from DATETIME(3), effective_to DATETIME(3),
  UNIQUE KEY uk_sku_ccy_open (channel_sku_id, currency, effective_to)
);
```

`pdm_variant` 补齐 `attrs_hash`：

```sql
  attrs_hash CHAR(64) NOT NULL COMMENT '写入时按 attr_key 升序拼接后 SHA-256',
  UNIQUE KEY uk_tenant_tpl_attrs (tenant_id, template_id, attrs_hash)
```

`pdm_sku` 补 `sku_type TINYINT`（0 单品 / 1 组合装），组合装 `variant_id` 允许 NULL；`pdm_sku_bundle` 补 `UNIQUE (sku_id, component_sku_id)` 并在 Service 层做自引用与环检测（展开深度上限 3）。

### 3.2 多租户与数据权限落地口径

每张新表必须显式二选一，写进 DDL 注释与 DO：

| 表 | 隔离方式 | DO 基类 | 说明 |
|---|---|---|---|
| `pdm_template` / `pdm_variant` / `pdm_sku` / `pdm_sku_bundle` / `pdm_*_attr` | 租户内 | `TenantBaseDO` + `tenant_id` | 产品库按租户隔离 |
| `som_channel_listing` / `som_channel_sku` | 租户内（=店铺所属租户） | `TenantBaseDO` | 与店铺同租户 |
| 分类/品牌/HS 等公共主数据（若建） | 平台级共享 | `BaseDO` + `@TenantIgnore` | 必须显式标注 |

数据权限（`DeptDataPermissionRuleCustomizer`）：

```java
@Configuration
public class ProductDataPermissionConfiguration {
    @Bean
    public DeptDataPermissionRuleCustomizer productDataPermissionRuleCustomizer() {
        return rule -> {
            rule.addDeptColumn(SkuDO.class, "dept_id");
            rule.addUserColumn(SkuDO.class, "owner_user_id");
        };
    }
}
```
配套：`pdm_sku` / `som_channel_listing` 增 `dept_id`、`owner_user_id`；抓单解析、定时任务等内部链路用 `@DataPermission(enable = false)` 显式关闭。

### 3.3 能力型 Api 契约模板（修 P1-9）

```java
// cbe-module-product-api
public interface ApiConstants {
    String NAME = "product-server";                       // 必须与 spring.application.name 一致
    String PREFIX = RpcConstants.RPC_API_PREFIX + "/product";
}

@FeignClient(name = ApiConstants.NAME)
public interface ProductSkuApi {
    /** 批量取履约快照；单次上限 500，超出由调用方分批 */
    @PostMapping(ApiConstants.PREFIX + "/sku/snapshot-list")
    CommonResult<List<SkuSnapshotRespDTO>> getSkuSnapshotList(@RequestBody Collection<Long> ids);

    /** 存在性校验（同步，走本地缓存 + Redis 二级缓存，超时 500ms，失败进异常池不重试） */
    @PostMapping(ApiConstants.PREFIX + "/sku/validate-list")
    CommonResult<List<Long>> validateSkuExists(@RequestBody Collection<Long> ids);
}
```

`SkuSnapshotRespDTO` 必须固定字段集（订单快照直接落库）：`id, skuCode, variantId, templateId, skuType, weightG, lengthMm, widthMm, heightMm, basePrice, baseCurrency, imageRef, purchaseType, complianceStatus, lifecycleStatus, version, updateTime`。

配套文档必须补一张**接口清单表**（REST 侧）：`方法 | 路径 | 权限码 | 入参 VO | 出参 VO | 是否导出`，路径不带 `/admin-api`（框架按 `**.controller.admin.**` 自动加前缀），分页统一 `PageParam`/`PageResult`，返回值统一 `CommonResult`，导出加 `@ApiAccessLog(operateType = EXPORT)`。

### 3.4 事件原子性（修 P1-8）

框架只有 Redis pub/sub、Redis Stream、RabbitMQ，没有事务消息。建议本地消息表 + XXL-Job 补偿：

```sql
CREATE TABLE product_event_outbox (
  id BIGINT AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
  event_type VARCHAR(64) NOT NULL, aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id BIGINT NOT NULL, version INT NOT NULL,
  changed_fields VARCHAR(512) NOT NULL, payload JSON NOT NULL,
  status TINYINT NOT NULL DEFAULT 0 COMMENT '0待投递 1已投递 2失败',
  retry_count INT NOT NULL DEFAULT 0, next_retry_time DATETIME DEFAULT NULL,
  create_time DATETIME, update_time DATETIME,
  PRIMARY KEY (id),
  UNIQUE KEY uk_event (aggregate_type, aggregate_id, event_type, version),
  KEY idx_status_retry (status, next_retry_time)
);
```
链路：业务写 + outbox 落库同一本地事务 → `afterCommit` 立即尝试投递 → XXL-Job 每分钟扫 `status=0/2 且 next_retry_time<=now` 重投 → 消费端按 `eventId` 幂等。投递通道建议 Redis Stream（有 consumer group 与 pending 重投 `RedisPendingMessageResendJob`），不用 pub/sub（无 ack，重启丢消息）。

### 3.5 验收清单可执行化

把第七节改写为"可验证断言 + 验证方式"，例如：

| 断言 | 验证方式 |
|---|---|
| `pdm_*` 表与 `product-api` 中无平台标识字段 | `grep -riE "asin\|seller_sku\|fnsku\|msku" product-api/src` 为空；DDL 全文检查 |
| 无跨租户数据泄漏 | 用两租户账号各建一个同 `sku_code`，互查不可见；或直接对 `pdm_sku` 执行无租户上下文 SQL 应报错 |
| L3 变更不写 L1/L2 | 单测断言 `SkuService.update` 调用链中无 Template/Variant Mapper 写操作 |
| 映射改绑后历史可解析 | 集成测试：改绑 → 用 30 天前成交时间解析，仍返回旧 productId |
| 事件不丢 | 注入 outbox 投递失败，断言 XXL-Job 重投成功且消费端只处理一次 |
| 依赖方向 | `mvn dependency:tree` 断言仅 `product-api` 被 shop/order 引用 |

---

## 4. 改造量评估

文档未声明改造量，实际远大于"8 张表"：

| 项 | 内容 | 量级 |
|---|---|---|
| `cbe-module-product-api` | 3 个 Api 接口 + 6~9 个 DTO + `ApiConstants` + `ErrorCodeConstants` | ~12 文件 |
| `cbe-module-product-server` | 4~6 个聚合 × (DO + Mapper + Service + ServiceImpl + Controller + 3 VO + Convert) + 枚举 + 数据权限配置 + outbox 投递作业 | 55~75 文件 |
| `cbe-module-shop-api/server` | 文档把 L4 主权交给 shop，但仓库无 shop 模块；至少含店铺、平台授权凭证、Listing 映射、解析能力 | 30~40 文件（第二个新模块） |
| 订单/履约 | `ord_order_item` 快照、异常池、精确到成交时刻的解析 —— 仓库**无 order 模块，pom 也无预留** | 未声明，属于最大缺口 |
| 建库脚本 | 8~12 张表 DDL + 字典 `system_dict_type/data` + 菜单 `system_menu` + 权限码 | 需新建 `sql/mysql/`（现状不存在） |
| 网关 | `product` 路由已在，`shop` 需新增 admin/app 两条 + 灰度元数据 | 少量 |
| 前端 `cbe-ui` | `src/api/product/*`、`src/views/product/{template,variant,sku,channel}/*`、4~5 组页面 + 菜单权限 | 与后端同量级 |

**结论：这不是"补一个模块"，而是三到四个模块的从零建设（product / shop / order-fulfillment）+ 全量 SQL 与权限种子。** 建议拆成三期：P1 = product L1~L3 + Api；P2 = shop L4 + 解析；P3 = 订单快照与履约。原文档把三期混在一份设计里，风险是"每期都不完整、每期都要改表"。

---

## 5. 需要拍板 / 请示的决策点

以下不是我能单方面裁决的，需业务主管与用户确认后我再定稿：

1. **产品主数据是否按租户隔离？**（决定 `tenant_id`、唯一键、跨租户复用能力）建议：租户内隔离，平台级公共字典另设。
2. **店铺是否等于租户？** 若一个租户经营多店铺，L4 的 `shop_id` 与 `tenant_id` 是两层，数据权限应按店铺再收一层。
3. **L3 的身份边界**（P1-7 的自相矛盾）：换货源 / 换采购类型 / 换制图版本，到底"新建 L3"还是"改字段"？这决定库存与历史订单归属，必须先回答。
4. **成本数据本期是否自建？** 若不自建，`cost_ref` 指向谁？利润核算能否延后。
5. **shop / order 模块是否在本期范围？** 若只做 product，L4 落地在哪、抓单链路谁承接需提前约定，否则 product 模块交付即"半成品"。
6. **ADR-06~12 与《CBE重构-产品域完整方案》是否入库？** 不入库则验收条款无效；建议把关键决策摘录到仓库 spec 目录，作为可追溯依据。
7. **表前缀最终口径**（`pdm_/som_` vs `product_`），涉及全量 DDL 与代码生成器模板，越晚改成本越高。

---

## 6. 一句话总结

模型分层（L1 款式 / L2 变体 / L3 交易实例 / L4 渠道标识）是正确且值得坚持的目标态；但当前稿缺"落地四件套"——租户与权限口径、可执行 DDL、接口与事件契约、模块与脚本清单。补齐这四项后可进入开发，建议按 product → shop → order 三期推进。
