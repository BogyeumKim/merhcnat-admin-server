package com.korpay.merchant.merchant.infrastructure.persistence.mapper;

import com.korpay.merchant.merchant.infrastructure.persistence.entity.MerchantEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** merchant 테이블 조회 (MyBatis-Plus BaseMapper) */
@Mapper
public interface MerchantMapper extends BaseMapper<MerchantEntity> {
}
