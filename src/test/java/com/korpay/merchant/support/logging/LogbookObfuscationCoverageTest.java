package com.korpay.merchant.support.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.type.filter.RegexPatternTypeFilter;

/**
 * 요청·응답 DTO 에 비밀처럼 보이는 필드가 생기면 Logbook 마스킹 목록(logbook.obfuscate.json-body-fields)에 있어야 한다.
 * 목록에 빠뜨리면 4xx 응답의 본문 로그에 원문이 남는다.
 */
class LogbookObfuscationCoverageTest {

	/** 비밀이거나 개인정보일 수 있는 이름(대소문자 무시, 이미 가린 masked* 제외) */
	private static final Pattern SECRET_LIKE = Pattern.compile("(?i)(?!masked)(.*(password|secret|token|nonce|jws|publickey|deviceid|challengeid|dih|attestation|phone|customername).*|keyid)");

	// otp 는 일부러 넣지 않는다: 짧게 만료되는 일회용 값이라 본문 로그에 남긴다(사용자 결정, CLAUDE.md).

	@Test
	void secretLikeDtoFieldsAreObfuscated() throws IOException {
		Set<String> masked = maskedFields();

		Set<String> missing = new TreeSet<>();
		for (String className : dtoClassNames()) {
			for (Field field : declaredFields(className)) {
				String name = field.getName();
				// 비밀 값은 문자열이다(passwordChangeRequired 같은 boolean·시각 필드는 대상 아님). Lombok 빌더 중복은 건너뛴다.
				if (Modifier.isStatic(field.getModifiers()) || field.getType() != String.class || className.endsWith("Builder")) {
					continue;
				}
				if (SECRET_LIKE.matcher(name).matches() && !masked.contains(name)) {
					missing.add(className.substring(className.lastIndexOf('.') + 1) + "." + name);
				}
			}
		}

		assertThat(missing).as("logbook.obfuscate.json-body-fields 에 추가할 필드").isEmpty();
	}

	private static Set<String> maskedFields() throws IOException {
		var sources = new YamlPropertySourceLoader()
				.load("application", new ClassPathResource("application.yaml"));
		Binder binder = new Binder(ConfigurationPropertySources.from(sources));
		List<String> fields = binder.bind("logbook.obfuscate.json-body-fields", Bindable.listOf(String.class)).get();
		return Set.copyOf(fields);
	}

	private static List<String> dtoClassNames() {
		ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
			@Override
			protected boolean isCandidateComponent(org.springframework.beans.factory.annotation.AnnotatedBeanDefinition definition) {
				return true; // 중첩·추상 여부와 무관하게 모두
			}
		};
		scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile("com\\.korpay\\.merchant\\..*\\.api\\.dto\\..*")));
		List<String> names = new ArrayList<>();
		for (BeanDefinition definition : scanner.findCandidateComponents("com.korpay.merchant")) {
			names.add(java.util.Objects.requireNonNull(definition.getBeanClassName()));
		}
		assertThat(names).as("DTO 스캔 결과").hasSizeGreaterThan(10);
		return names;
	}

	private static Field[] declaredFields(String className) {
		try {
			return Class.forName(className).getDeclaredFields();
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
	}
}
