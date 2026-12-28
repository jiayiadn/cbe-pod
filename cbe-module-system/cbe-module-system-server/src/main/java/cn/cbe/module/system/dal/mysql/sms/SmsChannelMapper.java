package cn.cbe.module.system.dal.mysql.sms;

import cn.cbe.framework.common.pojo.PageResult;
import cn.cbe.framework.mybatis.core.mapper.BaseMapperX;
import cn.cbe.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.cbe.module.system.controller.admin.sms.vo.channel.SmsChannelPageReqVO;
import cn.cbe.module.system.dal.dataobject.sms.SmsChannelDO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SmsChannelMapper extends BaseMapperX<SmsChannelDO> {

    default PageResult<SmsChannelDO> selectPage(SmsChannelPageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<SmsChannelDO>()
                .likeIfPresent(SmsChannelDO::getSignature, reqVO.getSignature())
                .eqIfPresent(SmsChannelDO::getStatus, reqVO.getStatus())
                .betweenIfPresent(SmsChannelDO::getCreateTime, reqVO.getCreateTime())
                .orderByDesc(SmsChannelDO::getId));
    }

    default SmsChannelDO selectByCode(String code) {
        return selectOne(SmsChannelDO::getCode, code);
    }

}
