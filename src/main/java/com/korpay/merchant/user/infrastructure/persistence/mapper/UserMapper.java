package com.korpay.merchant.user.infrastructure.persistence.mapper;

import com.korpay.merchant.user.infrastructure.persistence.entity.UserEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** user 테이블 CRUD (MyBatis-Plus BaseMapper) */
@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {
}
