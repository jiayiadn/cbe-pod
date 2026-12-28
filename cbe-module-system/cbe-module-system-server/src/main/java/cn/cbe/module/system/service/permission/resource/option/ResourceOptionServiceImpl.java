package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.framework.common.util.json.JsonUtils;
import cn.cbe.framework.datapermission.config.ResourcePermissionProperties;
import cn.cbe.framework.security.core.util.SecurityFrameworkUtils;
import cn.cbe.framework.tenant.core.context.TenantContextHolder;
import cn.cbe.module.system.api.permission.resource.ResourceOptionProvider;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionTreeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePreviewReqVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.dal.mysql.resource.ResourceTypeMapper;
import cn.cbe.module.system.service.permission.PermissionService;
import cn.cbe.module.system.service.permission.resource.meta.ResourceMetadataJdbcInspector;
import cn.cbe.module.system.service.permission.resource.meta.ResourceMetadataResolver;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_OPTION_IDS_LIMIT;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_OPTION_TYPE_DISABLED;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SELECT_ALL_LIMIT_EXCEEDED;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_NOT_EXISTS;

/**
 * 通用资源选项服务实现（设计 5.3 / 7.4 / 8.5 / 9.3 / 9.6）。
 */
@Service
@Slf4j
public class ResourceOptionServiceImpl implements ResourceOptionService {

    @Resource
    private ResourceMetadataResolver metadataResolver;
    @Resource
    private ResourceTypeMapper resourceTypeMapper;
    @Resource
    private ResourceMetadataJdbcInspector inspector;
    @Resource
    private ResourceOptionSqlBuilder sqlBuilder;
    @Resource
    private JdbcResourceOptionProvider jdbcProvider;
    @Resource
    private BeanResourceOptionRouter beanRouter;
    @Resource
    private ApiResourceOptionRouter apiRouter;
    @Resource
    private ResourcePermissionProperties properties;
    @Resource
    private PermissionService permissionService;

    @Override
    public ResourceOptionPageRespVO optionPage(ResourceOptionPageReqVO req) {
        ResourceTypeDO meta = loadMetaForQuery(req.getTypeCode(), req.getIds());
        Integer sourceType = meta.getSourceType();
        // BEAN 来源
        if (sourceType != null && sourceType == 3) {
            ResourceOptionProvider provider = beanRouter.route(req.getTypeCode(), meta.getOptionApi());
            if (provider == null) {
                throw exception(RESOURCE_OPTION_TYPE_DISABLED, req.getTypeCode());
            }
            return beanRouter.queryPage(provider, req);
        }
        // API 来源（一期占位，明确未启用）
        if (sourceType != null && sourceType == 2) {
            throw apiRouter.unavailable(meta.getOptionApi());
        }
        // TABLE（含 Registry 兜底但无表配置的类型，在构建期给出表不存在错误）
        return tablePage(meta, req, true);
    }

    @Override
    public List<ResourceOptionTreeRespVO> optionTree(String typeCode, String keyword) {
        ResourceTypeDO meta = metadataResolver.getEnabledDO(typeCode);
        if (meta == null) {
            throw exception(RESOURCE_TYPE_NOT_EXISTS, typeCode);
        }
        Integer sourceType = meta.getSourceType();
        if (sourceType != null && sourceType == 3) {
            ResourceOptionProvider provider = beanRouter.route(typeCode, meta.getOptionApi());
            if (provider != null) {
                return beanRouter.listTree(provider, typeCode, keyword);
            }
        }
        if (sourceType != null && sourceType == 2) {
            throw apiRouter.unavailable(meta.getOptionApi());
        }
        // TABLE 同表自关联树
        String parentColumn = resolveTreeParentColumn(meta);
        int maxRows = properties.getTreeMaxRows();
        OptionSqlRequest sqlReq = buildBaseRequest(meta);
        sqlReq.setKeyword(keyword);
        BuiltSql built = sqlBuilder.buildTree(sqlReq, parentColumn, maxRows + 1);
        List<JdbcResourceOptionProvider.TreeRow> rows = jdbcProvider.queryTreeRows(built);
        Long rootValue = resolveTreeRootValue(meta);
        if (rows.size() > maxRows) {
            log.warn("[optionTree][type({}) 树行数超过 {}，仅返回前 {} 行，建议改懒加载 parentValue]",
                    typeCode, maxRows, maxRows);
            rows = rows.subList(0, maxRows);
        }
        return jdbcProvider.assembleTree(rows, rootValue);
    }

    @Override
    public ResourceOptionPageRespVO previewOptions(ResourceTypePreviewReqVO req) {
        // 未保存配置体 -> DO（JSON 对象手动序列化到字符串列）
        ResourceTypeDO meta = new ResourceTypeDO();
        meta.setCode(req.getCode());
        meta.setName(req.getName());
        meta.setStatus(req.getStatus());
        meta.setSort(req.getSort());
        meta.setRemark(req.getRemark());
        meta.setSourceType(req.getSourceType());
        meta.setResourceTable(req.getResourceTable());
        meta.setValueColumn(req.getValueColumn());
        meta.setLabelColumn(req.getLabelColumn());
        meta.setLabelTemplate(req.getLabelTemplate());
        meta.setSecondaryColumn(req.getSecondaryColumn());
        meta.setSearchColumns(req.getSearchColumns());
        meta.setQueryFields(req.getQueryFields() == null ? null : JsonUtils.toJsonString(req.getQueryFields()));
        meta.setEnabledColumn(req.getEnabledColumn());
        meta.setEnabledValue(req.getEnabledValue());
        meta.setWhereSql(req.getWhereSql());
        meta.setWidgetType(req.getWidgetType());
        meta.setWidgetProps(req.getWidgetProps() == null ? "{}" : JsonUtils.toJsonString(req.getWidgetProps()));
        meta.setSupportAll(req.getSupportAll());
        meta.setSupportSelf(req.getSupportSelf());
        meta.setSupportCustom(req.getSupportCustom());
        meta.setDefaultColumn(req.getDefaultColumn());
        meta.setParentCode(req.getParentCode());
        meta.setParentColumn(req.getParentColumn());
        meta.setTreeEnabled(req.getTreeEnabled());
        meta.setTreeConfig(req.getTreeConfig() == null ? null : JsonUtils.toJsonString(req.getTreeConfig()));
        meta.setOptionApi(req.getOptionApi());
        meta.setDataScopeFilter(req.getDataScopeFilter());
        meta.setCacheTtlSeconds(req.getCacheTtlSeconds());
        // 保存前同样做表/列校验
        inspector.validateTableConfig(meta);

        ResourceOptionPageReqVO pageReq = new ResourceOptionPageReqVO();
        pageReq.setTypeCode(req.getCode());
        pageReq.setPageNo(req.getPageNo() == null ? 1 : req.getPageNo());
        pageReq.setPageSize(req.getPageSize() == null ? 20 : req.getPageSize());
        pageReq.setKeyword(req.getKeyword());
        // 预览不落库、不做调用者范围裁剪
        return tablePage(meta, pageReq, false);
    }

    // ==================== TABLE 来源核心流程 ====================

    private ResourceOptionPageRespVO tablePage(ResourceTypeDO meta, ResourceOptionPageReqVO req,
                                               boolean applyScopeFilter) {
        int pageSize = clampPageSize(req.getPageSize());
        List<Long> requestIds = normalizeIds(req.getIds());

        OptionSqlRequest sqlReq = buildBaseRequest(meta);

        // 模式一：ids 回显（设计 7.4.1 / 9.3）
        if (requestIds != null && !requestIds.isEmpty()) {
            if (requestIds.size() > properties.getIdsEchoLimit()) {
                throw exception(RESOURCE_OPTION_IDS_LIMIT, properties.getIdsEchoLimit());
            }
            sqlReq.setIds(requestIds);
            BuiltSql built = sqlBuilder.buildIds(sqlReq);
            List<ResourceOptionRespVO> list = jdbcProvider.queryOptions(meta, built);
            Set<Long> foundIds = new LinkedHashSet<>();
            for (ResourceOptionRespVO vo : list) {
                foundIds.add(vo.getValue());
            }
            List<Long> missingIds = new ArrayList<>();
            for (Long id : requestIds) {
                if (!foundIds.contains(id)) {
                    missingIds.add(id);
                }
            }
            ResourceOptionPageRespVO resp = new ResourceOptionPageRespVO();
            resp.setList(list);
            resp.setTotal((long) list.size());
            resp.setMissingIds(missingIds);
            return resp;
        }

        // 调用者可见范围裁剪（8.5：类型开关或全局开关；ALL/超管不裁剪）
        if (applyScopeFilter && isScopeFilterEnabled(meta)) {
            sqlReq.setRestrictIds(resolveCallerRestrictIds(req.getTypeCode()));
        }

        // 模式二：selectAllMode 返回 allMatchedIds
        if (Boolean.TRUE.equals(req.getSelectAllMode())) {
            int limit = resolveSelectAllLimit(meta);
            BuiltSql built = sqlBuilder.buildSelectAllIds(sqlReq, limit + 1);
            List<Long> allMatched = jdbcProvider.queryIds(built);
            if (allMatched.size() > limit) {
                throw exception(RESOURCE_SELECT_ALL_LIMIT_EXCEEDED, limit);
            }
            ResourceOptionPageRespVO resp = new ResourceOptionPageRespVO();
            resp.setAllMatchedIds(allMatched);
            resp.setTotal((long) allMatched.size());
            return resp;
        }

        // 模式三：普通分页（count + page）
        int pageNo = req.getPageNo() == null || req.getPageNo() < 1 ? 1 : req.getPageNo();
        sqlReq.setKeyword(req.getKeyword());
        sqlReq.setConditions(req.getConditions());
        sqlReq.setParentValue(req.getParentValue());
        long total = jdbcProvider.count(sqlBuilder.buildCount(sqlReq));
        int offset = (pageNo - 1) * pageSize;
        List<ResourceOptionRespVO> list = jdbcProvider.queryOptions(meta,
                sqlBuilder.buildPage(sqlReq, pageSize, offset));
        ResourceOptionPageRespVO resp = new ResourceOptionPageRespVO();
        resp.setList(list);
        resp.setTotal(total);
        return resp;
    }

    private OptionSqlRequest buildBaseRequest(ResourceTypeDO meta) {
        OptionSqlRequest sqlReq = new OptionSqlRequest();
        sqlReq.setMeta(meta);
        sqlReq.setAvailableColumns(inspector.existingColumns(meta.getResourceTable()));
        sqlReq.setTenantId(TenantContextHolder.getTenantId());
        // 存储的 whereSql 在保存时已做超管+黑名单校验，执行期信任并再走一次黑名单防御
        sqlReq.setRawWhereAllowed(true);
        return sqlReq;
    }

    /**
     * 加载可查询类型：启用走合并快照；停用类型仅 ids 回显放行（9.6），其余拒绝。
     */
    private ResourceTypeDO loadMetaForQuery(String typeCode, List<Long> ids) {
        ResourceTypeDO meta = metadataResolver.getEnabledDO(typeCode);
        if (meta != null) {
            return meta;
        }
        ResourceTypeDO any = resourceTypeMapper.selectByCode(typeCode);
        if (any == null) {
            throw exception(RESOURCE_TYPE_NOT_EXISTS, typeCode);
        }
        if (ids == null || ids.isEmpty()) {
            throw exception(RESOURCE_OPTION_TYPE_DISABLED, typeCode);
        }
        return any;
    }

    private boolean isScopeFilterEnabled(ResourceTypeDO meta) {
        return properties.isOptionScopeFilter() || Boolean.TRUE.equals(meta.getDataScopeFilter());
    }

    /**
     * 非超管调用者在该类型上的 CUSTOM 可见 ID 集合：
     * ALL -> null（不裁剪）；CUSTOM -> ids；无授权/仅 SELF -> 空集合（候选为空）。
     * 超管的聚合结果天然 all=true。
     */
    private java.util.Collection<Long> resolveCallerRestrictIds(String typeCode) {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        if (userId == null) {
            return List.of();
        }
        ResourceScopeRespDTO scope = permissionService.getUserResourceScope(userId);
        if (scope == null || scope.getGrants() == null) {
            return List.of();
        }
        ResourceGrantDTO grant = scope.getGrants().get(typeCode);
        if (grant == null) {
            return List.of();
        }
        if (Boolean.TRUE.equals(grant.getAll())) {
            return null;
        }
        return grant.getResourceIds() == null ? List.of() : grant.getResourceIds();
    }

    private int resolveSelectAllLimit(ResourceTypeDO meta) {
        if (meta.getWidgetProps() != null && !meta.getWidgetProps().isBlank()) {
            try {
                Map<String, Object> props = JsonUtils.parseMap(meta.getWidgetProps());
                Object v = props == null ? null : props.get("selectAllLimit");
                if (v instanceof Number n) {
                    return n.intValue();
                }
            } catch (Exception ignored) {
                // 回落全局默认
            }
        }
        return properties.getSelectAllLimit();
    }

    private String resolveTreeParentColumn(ResourceTypeDO meta) {
        if (meta.getTreeConfig() != null && !meta.getTreeConfig().isBlank()) {
            try {
                Map<String, Object> tree = JsonUtils.parseMap(meta.getTreeConfig());
                Object parent = tree == null ? null : tree.get("parentColumn");
                if (parent != null && !parent.toString().isBlank()) {
                    return parent.toString();
                }
            } catch (Exception ignored) {
                // 回落 parentColumn
            }
        }
        return meta.getParentColumn();
    }

    private Long resolveTreeRootValue(ResourceTypeDO meta) {
        if (meta.getTreeConfig() != null && !meta.getTreeConfig().isBlank()) {
            try {
                Map<String, Object> tree = JsonUtils.parseMap(meta.getTreeConfig());
                Object root = tree == null ? null : tree.get("rootValue");
                if (root instanceof Number n) {
                    return n.longValue();
                }
                if (root != null) {
                    return Long.parseLong(root.toString());
                }
            } catch (Exception ignored) {
                // 默认 0
            }
        }
        return 0L;
    }

    private int clampPageSize(Integer pageSize) {
        int max = properties.getOptionPageSizeMax();
        if (pageSize == null || pageSize < 1) {
            return 30;
        }
        return Math.min(pageSize, max);
    }

    private List<Long> normalizeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        return new ArrayList<>(new LinkedHashSet<>(ids));
    }

}
