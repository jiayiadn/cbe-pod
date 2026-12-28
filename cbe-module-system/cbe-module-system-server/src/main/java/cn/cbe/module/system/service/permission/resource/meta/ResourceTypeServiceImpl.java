package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.framework.common.pojo.PageResult;
import cn.cbe.framework.common.util.json.JsonUtils;
import cn.cbe.framework.common.util.object.BeanUtils;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceQueryFieldVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableScanReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePageReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePreviewReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeSaveReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.TableColumnRespVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.dal.mysql.permission.RoleResourceGrantMapper;
import cn.cbe.module.system.dal.mysql.resource.ResourceTableBindingMapper;
import cn.cbe.module.system.dal.mysql.resource.ResourceTypeMapper;
import cn.cbe.module.system.service.permission.resource.option.ResourceOptionService;
import cn.cbe.module.system.service.permission.resource.option.ResourceOptionSqlBuilder;
import cn.cbe.module.system.service.permission.resource.support.ResourceGrantGuard;
import com.mzt.logapi.starter.annotation.LogRecord;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_CODE_DUPLICATE;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_CODE_IMMUTABLE;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_NOT_EXISTS;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_REFERENCED;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_WIDGET_CONFIG_INVALID;

/**
 * 资源类型元数据配置 Service 实现（设计 5.4 / 7.3）。
 */
@Service
@Slf4j
public class ResourceTypeServiceImpl implements ResourceTypeService {

    private static final Set<String> ALLOWED_WIDGET_TYPES =
            Set.of("CHECKBOX", "SELECT", "TREE_SELECT", "TRANSFER", "CUSTOM");
    private static final Set<String> ALLOWED_OPERATORS = Set.of("EQ", "LIKE", "IN");

    private static final String LOG_TYPE = "资源权限配置";

    @Resource
    private ResourceTypeMapper resourceTypeMapper;
    @Resource
    private ResourceTableBindingMapper bindingMapper;
    @Resource
    private RoleResourceGrantMapper grantMapper;
    @Resource
    private ResourceMetadataResolver metadataResolver;
    @Resource
    private ResourceMetadataJdbcInspector inspector;
    @Resource
    private ResourceOptionSqlBuilder sqlBuilder;
    @Resource
    private ResourceOptionService resourceOptionService;
    @Resource
    private ResourceGrantGuard grantGuard;
    @Resource
    private DbResourceBindingProvider dbResourceBindingProvider;

    @Override
    public PageResult<ResourceTypeRespVO> getResourceTypePage(ResourceTypePageReqVO reqVO) {
        PageResult<ResourceTypeDO> page = resourceTypeMapper.selectPage(reqVO);
        List<ResourceTypeRespVO> list = page.getList().stream()
                .map(metadataResolver::toMetaVO).toList();
        return new PageResult<>(list, page.getTotal());
    }

    @Override
    public ResourceTypeRespVO getResourceType(Long id) {
        ResourceTypeDO DO = resourceTypeMapper.selectById(id);
        if (DO == null) {
            throw exception(RESOURCE_TYPE_NOT_EXISTS, id);
        }
        return metadataResolver.toMetaVO(DO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @LogRecord(type = LOG_TYPE, subType = "创建资源类型", bizNo = "{{#reqVO.code}}",
            success = "创建资源类型【{{#reqVO.code}}】")
    public Long createResourceType(ResourceTypeSaveReqVO reqVO) {
        // 1. code 租户内未删除范围判重（正则已由 @Pattern 校验）
        if (resourceTypeMapper.selectByCode(reqVO.getCode()) != null) {
            throw exception(RESOURCE_TYPE_CODE_DUPLICATE, reqVO.getCode());
        }
        // 2. JSON / 组件配置轻校验
        validateConfig(reqVO);
        // 3. whereSql 仅超管可写 + 黑名单
        sqlBuilder.validateWhereSql(reqVO.getWhereSql(), grantGuard.isCurrentSuperAdmin());
        // 4. DO 转换并落库
        ResourceTypeDO DO = toDO(reqVO);
        applyDefaults(DO);
        // 5. TABLE 来源表/列存在性 + 系统前缀保护
        inspector.validateTableConfig(DO);
        resourceTypeMapper.insert(DO);
        metadataResolver.invalidate();
        return DO.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @LogRecord(type = LOG_TYPE, subType = "更新资源类型", bizNo = "{{#reqVO.id}}",
            success = "更新资源类型【{{#reqVO.code}}】")
    public void updateResourceType(ResourceTypeSaveReqVO reqVO) {
        ResourceTypeDO existing = resourceTypeMapper.selectById(reqVO.getId());
        if (existing == null) {
            throw exception(RESOURCE_TYPE_NOT_EXISTS, reqVO.getId());
        }
        // code 不可变（设计 7.3 / 9.6）
        if (!existing.getCode().equals(reqVO.getCode())) {
            throw exception(RESOURCE_TYPE_CODE_IMMUTABLE);
        }
        validateConfig(reqVO);
        sqlBuilder.validateWhereSql(reqVO.getWhereSql(), grantGuard.isCurrentSuperAdmin());
        ResourceTypeDO update = toDO(reqVO);
        applyDefaults(update);
        inspector.validateTableConfig(update);
        resourceTypeMapper.updateById(update);
        metadataResolver.invalidate();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @LogRecord(type = LOG_TYPE, subType = "删除资源类型", bizNo = "{{#id}}",
            success = "删除资源类型 id={{#id}}")
    public void deleteResourceType(Long id) {
        ResourceTypeDO existing = resourceTypeMapper.selectById(id);
        if (existing == null) {
            throw exception(RESOURCE_TYPE_NOT_EXISTS, id);
        }
        // 引用保护：存在有效授权行时禁删（设计 5.4）
        Long referenced = grantMapper.selectCountByResourceType(existing.getCode());
        if (referenced != null && referenced > 0) {
            throw exception(RESOURCE_TYPE_REFERENCED, existing.getCode(), referenced);
        }
        resourceTypeMapper.deleteById(id);
        // 级联逻辑删绑定
        bindingMapper.deleteByResourceType(existing.getCode());
        metadataResolver.invalidate();
        dbResourceBindingProvider.invalidate();
    }

    @Override
    @LogRecord(type = LOG_TYPE, subType = "启停资源类型", bizNo = "{{#id}}",
            success = "启停资源类型 id={{#id}} status={{#status}}")
    public void updateResourceTypeStatus(Long id, Integer status) {
        ResourceTypeDO existing = resourceTypeMapper.selectById(id);
        if (existing == null) {
            throw exception(RESOURCE_TYPE_NOT_EXISTS, id);
        }
        ResourceTypeDO update = new ResourceTypeDO();
        update.setId(id);
        update.setStatus(status);
        resourceTypeMapper.updateById(update);
        metadataResolver.invalidate();
    }

    @Override
    public void refreshCache() {
        metadataResolver.invalidate();
    }

    @Override
    public List<TableColumnRespVO> getTableColumns(String tableName) {
        return inspector.listColumns(tableName);
    }

    @Override
    public List<TableColumnRespVO> scanBindings(ResourceTableScanReqVO reqVO) {
        return inspector.scanTablesWithColumn(reqVO.getColumnName(), reqVO.getTablePrefix());
    }

    @Override
    public ResourceOptionPageRespVO previewOptions(ResourceTypePreviewReqVO reqVO) {
        return resourceOptionService.previewOptions(reqVO);
    }

    // ==================== 内部工具 ====================

    private ResourceTypeDO toDO(ResourceTypeSaveReqVO reqVO) {
        ResourceTypeDO DO = BeanUtils.toBean(reqVO, ResourceTypeDO.class);
        DO.setQueryFields(reqVO.getQueryFields() == null ? null
                : JsonUtils.toJsonString(reqVO.getQueryFields()));
        DO.setWidgetProps(reqVO.getWidgetProps() == null ? "{}"
                : JsonUtils.toJsonString(reqVO.getWidgetProps()));
        DO.setTreeConfig(reqVO.getTreeConfig() == null ? null
                : JsonUtils.toJsonString(reqVO.getTreeConfig()));
        return DO;
    }

    private void applyDefaults(ResourceTypeDO DO) {
        if (DO.getValueColumn() == null || DO.getValueColumn().isBlank()) {
            DO.setValueColumn("id");
        }
        if (DO.getLabelColumn() == null || DO.getLabelColumn().isBlank()) {
            DO.setLabelColumn("name");
        }
        if (DO.getSearchColumns() == null) {
            DO.setSearchColumns("");
        }
        if (DO.getWhereSql() == null) {
            DO.setWhereSql("");
        }
        if (DO.getWidgetProps() == null || DO.getWidgetProps().isBlank()) {
            DO.setWidgetProps("{}");
        }
        if (DO.getSupportAll() == null) {
            DO.setSupportAll(Boolean.TRUE);
        }
        if (DO.getSupportSelf() == null) {
            DO.setSupportSelf(Boolean.FALSE);
        }
        if (DO.getSupportCustom() == null) {
            DO.setSupportCustom(Boolean.TRUE);
        }
        if (DO.getDefaultColumn() == null) {
            DO.setDefaultColumn("");
        }
        if (DO.getTreeEnabled() == null) {
            DO.setTreeEnabled(Boolean.FALSE);
        }
        if (DO.getDataScopeFilter() == null) {
            DO.setDataScopeFilter(Boolean.FALSE);
        }
        if (DO.getCacheTtlSeconds() == null) {
            DO.setCacheTtlSeconds(60);
        }
    }

    /**
     * 轻量 JSON Schema 校验（设计 9.20）：组件枚举、queryFields 必填键与操作符、widgetProps 数值范围。
     */
    private void validateConfig(ResourceTypeSaveReqVO reqVO) {
        if (!ALLOWED_WIDGET_TYPES.contains(reqVO.getWidgetType())) {
            throw exception(RESOURCE_WIDGET_CONFIG_INVALID, "widgetType 仅支持 " + ALLOWED_WIDGET_TYPES);
        }
        List<ResourceQueryFieldVO> fields = reqVO.getQueryFields();
        if (fields != null) {
            for (ResourceQueryFieldVO f : fields) {
                if (f == null || f.getField() == null || f.getField().isBlank()) {
                    throw exception(RESOURCE_WIDGET_CONFIG_INVALID, "queryFields 存在空 field");
                }
                if (f.getOperator() != null && !f.getOperator().isBlank()
                        && !ALLOWED_OPERATORS.contains(f.getOperator().trim().toUpperCase())) {
                    throw exception(RESOURCE_WIDGET_CONFIG_INVALID,
                            "queryFields.operator 仅支持 EQ/LIKE/IN：" + f.getOperator());
                }
            }
        }
        Map<String, Object> props = reqVO.getWidgetProps();
        if (props != null) {
            validateNumberRange(props, "columns", 1, 12);
            validateNumberRange(props, "pageSize", 1, 200);
            validateNumberRange(props, "selectAllLimit", 1, 50000);
        }
        if (reqVO.getTreeConfig() != null && Boolean.TRUE.equals(reqVO.getTreeEnabled())) {
            Object parent = reqVO.getTreeConfig().get("parentColumn");
            if ((parent == null || parent.toString().isBlank())
                    && (reqVO.getParentColumn() == null || reqVO.getParentColumn().isBlank())) {
                throw exception(RESOURCE_WIDGET_CONFIG_INVALID, "树模式必须配置 treeConfig.parentColumn 或 parentColumn");
            }
        }
    }

    private void validateNumberRange(Map<String, Object> props, String key, int min, int max) {
        Object v = props.get(key);
        if (v == null) {
            return;
        }
        if (!(v instanceof Number n)) {
            throw exception(RESOURCE_WIDGET_CONFIG_INVALID, "widgetProps." + key + " 必须是数字");
        }
        int iv = n.intValue();
        if (iv < min || iv > max) {
            throw exception(RESOURCE_WIDGET_CONFIG_INVALID,
                    "widgetProps." + key + " 超出范围 [" + min + "," + max + "]");
        }
    }

}
