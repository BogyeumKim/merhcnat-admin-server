package com.app.demo.merchant.infrastructure.persistence;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** merchant 테이블 조회 (MyBatis-Plus BaseMapper) */
@Mapper
public interface MerchantMapper extends BaseMapper<MerchantEntity> {
}
