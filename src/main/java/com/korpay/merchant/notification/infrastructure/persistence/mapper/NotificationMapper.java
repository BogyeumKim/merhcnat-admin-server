package com.korpay.merchant.notification.infrastructure.persistence.mapper;

import com.korpay.merchant.notification.infrastructure.persistence.entity.NotificationEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** notification 테이블 CRUD (MyBatis-Plus BaseMapper) */
@Mapper
public interface NotificationMapper extends BaseMapper<NotificationEntity> {
}
