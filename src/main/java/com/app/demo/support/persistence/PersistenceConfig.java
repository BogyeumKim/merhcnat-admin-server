package com.app.demo.support.persistence;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** MyBatis-Plus 매퍼 스캔 설정. 매퍼는 각 맥락의 infrastructure.persistence.mapper 에 둔다. */
@Configuration
@MapperScan({"com.app.demo.user.infrastructure.persistence.mapper", "com.app.demo.notice.infrastructure.persistence.mapper",
		"com.app.demo.appstatus.infrastructure.persistence.mapper", "com.app.demo.merchant.infrastructure.persistence.mapper",
		"com.app.demo.notification.infrastructure.persistence.mapper"})
public class PersistenceConfig {
}
