package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.framework.common.util.object.BeanUtils;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableBindingRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableBindingSaveReqVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTableBindingDO;
import cn.cbe.module.system.dal.mysql.resource.ResourceTableBindingMapper;
import cn.cbe.module.system.service.permission.resource.support.ResourceIdentifiers;
import com.mzt.logapi.starter.annotation.LogRecord;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_BINDING_DUPLICATE;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_COLUMN_NOT_EXISTS;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TABLE_FORBIDDEN;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TABLE_NOT_EXISTS;

/**
 * 业务表列绑定 Service 实现：重复保护、表/列元数据校验、写后失效元数据缓存。
 */
@Service
public class ResourceTableBindingServiceImpl implements ResourceTableBindingService {

    private static final Set<Integer> ALLOWED_MATCH_TYPES = Set.of(1, 2);

    @Resource
    private ResourceTableBindingMapper bindingMapper;
    @Resource
    private ResourceMetadataJdbcInspector inspector;
    @Resource
    private ResourceMetadataResolver metadataResolver;
    @Resource
    private DbResourceBindingProvider dbResourceBindingProvider;

    @Override
    public List<ResourceTableBindingRespVO> getBindingList(String resourceType) {
        return BeanUtils.toBean(bindingMapper.selectListByResourceType(resourceType),
                ResourceTableBindingRespVO.class);
    }

    @Override
    @LogRecord(type = "资源权限配置", subType = "新增业务表绑定",
            bizNo = "{{#reqVO.resourceType}} + {{#reqVO.tableName}}.{{#reqVO.columnName}}",
            success = "新增绑定 {{#reqVO.resourceType}} -> {{#reqVO.tableName}}.{{#reqVO.columnName}}")
    public Long createBinding(ResourceTableBindingSaveReqVO reqVO) {
        // 1. 标识符与系统前缀校验
        String table = reqVO.getTableName().trim().toLowerCase();
        String column = reqVO.getColumnName().trim().toLowerCase();
        if (!ResourceIdentifiers.isSafeIdentifier(table)) {
            throw exception(RESOURCE_TABLE_NOT_EXISTS, table);
        }
        if (ResourceIdentifiers.isForbiddenTable(table)) {
            throw exception(RESOURCE_TABLE_FORBIDDEN, table);
        }
        if (!ResourceIdentifiers.isSafeIdentifier(column)) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, table, column);
        }
        if (!ALLOWED_MATCH_TYPES.contains(reqVO.getMatchType())) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, table, "matchType=" + reqVO.getMatchType());
        }
        // 2. 表/列真实存在
        if (!inspector.tableExists(table)) {
            throw exception(RESOURCE_TABLE_NOT_EXISTS, table);
        }
        Set<String> columns = inspector.existingColumns(table);
        if (!columns.contains(column)) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, table, column);
        }
        // 3. 同 type + table + column 重复保护
        ResourceTableBindingDO duplicate = bindingMapper.selectByTypeTableColumn(
                reqVO.getResourceType(), table, column);
        if (duplicate != null) {
            throw exception(RESOURCE_BINDING_DUPLICATE, reqVO.getResourceType(), table, column);
        }
        // 4. 落库
        ResourceTableBindingDO binding = new ResourceTableBindingDO();
        binding.setResourceType(reqVO.getResourceType());
        binding.setTableName(table);
        binding.setColumnName(column);
        binding.setMatchType(reqVO.getMatchType());
        binding.setEnabled(reqVO.getEnabled() == null ? Boolean.TRUE : reqVO.getEnabled());
        bindingMapper.insert(binding);
        metadataResolver.invalidate();
        dbResourceBindingProvider.invalidate();
        return binding.getId();
    }

    @Override
    @LogRecord(type = "资源权限配置", subType = "删除业务表绑定", bizNo = "{{#id}}",
            success = "删除业务表绑定 id={{#id}}")
    public void deleteBinding(Long id) {
        bindingMapper.deleteById(id);
        metadataResolver.invalidate();
        dbResourceBindingProvider.invalidate();
    }

}
