package com.korpay.merchant.support.persistence;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** MyBatis-Plus 매퍼 스캔 설정. 매퍼는 각 맥락의 infrastructure.persistence.mapper 에 둔다. */
@Configuration
@MapperScan({"com.korpay.merchant.user.infrastructure.persistence.mapper", "com.korpay.merchant.notice.infrastructure.persistence.mapper",
		"com.korpay.merchant.appstatus.infrastructure.persistence.mapper", "com.korpay.merchant.merchant.infrastructure.persistence.mapper",
		"com.korpay.merchant.notification.infrastructure.persistence.mapper", "com.korpay.merchant.auth.infrastructure.persistence.mapper"})
public class PersistenceConfig {
}
