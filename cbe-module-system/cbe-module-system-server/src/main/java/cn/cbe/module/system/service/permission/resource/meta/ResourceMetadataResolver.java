package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.framework.common.util.json.JsonUtils;
import cn.cbe.framework.datapermission.config.ResourcePermissionProperties;
import cn.cbe.module.system.api.permission.resource.ResourceTypeProvider;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceQueryFieldVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeRespVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.dal.mysql.resource.ResourceTypeMapper;
import cn.cbe.module.system.service.permission.resource.ResourceTypeRegistry;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 元数据合并解析器（设计 7.2 / 8.6）。
 *
 * 合并规则：DB {@code system_resource_type(status=0)} 与 {@link ResourceTypeRegistry}
 * 内建枚举/SPI 同 code 时 DB 字段覆盖枚举默认；DB 不存在的 code 以枚举兜底，
 * 保证未执行 v2 seed 时 P0 面板与规则仍可用。
 *
 * 缓存：单 key 快照（类型列表）Guava 本地缓存，TTL 取默认 60s；配置/绑定写操作与
 * refresh-cache 主动 {@link #invalidate()}。集群 Pub/Sub 仅预留（见实施记录）。
 */
@Component
@Slf4j
public class ResourceMetadataResolver {

    private static final String SNAPSHOT_KEY = "enabledTypes";

    @Resource
    private ResourceTypeMapper resourceTypeMapper;
    @Resource
    private ResourceTypeRegistry resourceTypeRegistry;
    @Resource
    private ResourcePermissionProperties properties;

    /**
     * value 为不可变快照：code -> 启用中的 DO（含 Registry 兜底的临时 DO）
     */
    private final Cache<String, Map<String, ResourceTypeDO>> snapshotCache = CacheBuilder.newBuilder()
            .expireAfterWrite(60, TimeUnit.SECONDS)
            .maximumSize(4)
            .build();

    /**
     * 失效元数据快照（类型/绑定写操作、refresh-cache 调用）。
     */
    public void invalidate() {
        snapshotCache.invalidateAll();
    }

    /**
     * 全部启用类型的合并 DO（DB 启用行覆盖 Registry 默认；Registry 独有 code 兜底）。
     */
    public List<ResourceTypeDO> listEnabledDO() {
        return new ArrayList<>(getSnapshot().values());
    }

    /**
     * 按 code 获取启用类型 DO；不存在或已停用返回 {@code null}。
     * 注意：Registry 兜底类型也会返回一个仅含基础字段的临时 DO（sourceType 为 null）。
     */
    public ResourceTypeDO getEnabledDO(String code) {
        if (code == null) {
            return null;
        }
        return getSnapshot().get(code);
    }

    /**
     * 角色面板 / resource-type-list 使用的合并 VO（含解析后的 JSON 对象）。
     */
    public List<ResourceTypeRespVO> listEnabledMetaVO() {
        List<ResourceTypeRespVO> result = new ArrayList<>();
        for (ResourceTypeDO DO : listEnabledDO()) {
            result.add(toMetaVO(DO));
        }
        return result;
    }

    /**
     * DO -> 面板/详情 VO，解析 JSON 列；单行 JSON 损坏不拖垮整个列表（设计 7.2）。
     */
    public ResourceTypeRespVO toMetaVO(ResourceTypeDO d) {
        ResourceTypeRespVO vo = new ResourceTypeRespVO();
        vo.setId(d.getId());
        vo.setCode(d.getCode());
        vo.setType(d.getCode());
        vo.setName(d.getName());
        vo.setStatus(d.getStatus());
        vo.setSort(d.getSort());
        vo.setRemark(d.getRemark());
        vo.setSourceType(d.getSourceType());
        vo.setResourceTable(d.getResourceTable());
        vo.setValueColumn(d.getValueColumn());
        vo.setLabelColumn(d.getLabelColumn());
        vo.setLabelTemplate(d.getLabelTemplate());
        vo.setSecondaryColumn(d.getSecondaryColumn());
        vo.setSearchColumns(d.getSearchColumns());
        vo.setEnabledColumn(d.getEnabledColumn());
        vo.setEnabledValue(d.getEnabledValue());
        vo.setWhereSql(d.getWhereSql());
        vo.setWidgetType(d.getWidgetType());
        vo.setSupportAll(d.getSupportAll());
        vo.setSupportSelf(d.getSupportSelf());
        vo.setSupportCustom(d.getSupportCustom());
        vo.setDefaultColumn(d.getDefaultColumn());
        vo.setParentCode(d.getParentCode());
        vo.setParentColumn(d.getParentColumn());
        vo.setTreeEnabled(d.getTreeEnabled());
        vo.setOptionApi(d.getOptionApi());
        vo.setDataScopeFilter(d.getDataScopeFilter());
        vo.setCacheTtlSeconds(d.getCacheTtlSeconds());
        vo.setUpdateTime(d.getUpdateTime());
        // JSON 列解析（失败仅告警并留空，不影响基础元数据）
        if (d.getQueryFields() != null && !d.getQueryFields().isBlank()) {
            try {
                vo.setQueryFields(JsonUtils.parseArray(d.getQueryFields(), ResourceQueryFieldVO.class));
            } catch (Exception ex) {
                log.warn("[toMetaVO][code({}) queryFields JSON 解析失败: {}]", d.getCode(), ex.getMessage());
            }
        }
        if (d.getWidgetProps() != null && !d.getWidgetProps().isBlank()) {
            try {
                vo.setWidgetProps(JsonUtils.parseMap(d.getWidgetProps()));
            } catch (Exception ex) {
                log.warn("[toMetaVO][code({}) widgetProps JSON 解析失败: {}]", d.getCode(), ex.getMessage());
            }
        }
        if (d.getTreeConfig() != null && !d.getTreeConfig().isBlank()) {
            try {
                vo.setTreeConfig(JsonUtils.parseMap(d.getTreeConfig()));
            } catch (Exception ex) {
                log.warn("[toMetaVO][code({}) treeConfig JSON 解析失败: {}]", d.getCode(), ex.getMessage());
            }
        }
        return vo;
    }

    private Map<String, ResourceTypeDO> getSnapshot() {
        try {
            return snapshotCache.get(SNAPSHOT_KEY, this::loadSnapshot);
        } catch (Exception ex) {
            // Guava load 异常时降级直接查一次，不缓存
            log.error("[getSnapshot][加载元数据快照失败，降级实时合并]", ex);
            return loadSnapshot();
        }
    }

    private Map<String, ResourceTypeDO> loadSnapshot() {
        Map<String, ResourceTypeDO> merged = new LinkedHashMap<>();
        // 1. Registry 内建/SPI 打底
        for (ResourceTypeProvider provider : resourceTypeRegistry.listAll()) {
            merged.put(provider.getType(), toFallbackDO(provider));
        }
        // 2. DB 启用行覆盖/追加（metadataDbEnabled=false 时仅用 Registry，P0 模式）
        if (properties.isMetadataDbEnabled()) {
            List<ResourceTypeDO> dbList = resourceTypeMapper.selectListByStatus(0);
            for (ResourceTypeDO db : dbList) {
                merged.put(db.getCode(), db);
            }
        }
        return merged;
    }

    /**
     * Registry Provider -> 仅含基础字段的临时 DO（无 id/表配置，供合并兜底与超管 ALL 枚举）。
     */
    private ResourceTypeDO toFallbackDO(ResourceTypeProvider provider) {
        ResourceTypeDO d = new ResourceTypeDO();
        d.setCode(provider.getType());
        d.setName(provider.getName());
        d.setSort(provider.getSort());
        d.setStatus(0);
        d.setSupportAll(provider.supportAll());
        d.setSupportSelf(provider.supportSelf());
        d.setSupportCustom(Boolean.TRUE);
        d.setWidgetType("SELECT");
        d.setSourceType(null);
        d.setDataScopeFilter(Boolean.FALSE);
        d.setTreeEnabled(Boolean.FALSE);
        d.setCacheTtlSeconds(60);
        return d;
    }

}
