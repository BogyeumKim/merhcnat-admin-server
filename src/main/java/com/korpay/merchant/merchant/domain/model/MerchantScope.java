package com.korpay.merchant.merchant.domain.model;

import com.korpay.merchant.support.security.UserRole;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 사용자가 볼 수 있는 가맹점 범위: 역할 + 범위 ID. 가맹점 조회는 모두 이 범위 조건을 붙인다.
 * <table>
 *   <caption>역할 → merchant 조건</caption>
 *   <tr><th>역할</th><th>범위 ID(user 컬럼)</th><th>조건</th></tr>
 *   <tr><td>CO_NO</td><td>cono</td><td>company_number = 범위 ID</td></tr>
 *   <tr><td>MID</td><td>mid</td><td>merchant_id = 범위 ID</td></tr>
 *   <tr><td>GID</td><td>gid</td><td>gid = 범위 ID</td></tr>
 *   <tr><td>L3_VID</td><td>vid</td><td>l3_vid = 범위 ID</td></tr>
 *   <tr><td>L2_VID</td><td>vid</td><td>l2_vid = 범위 ID</td></tr>
 *   <tr><td>L1_VID</td><td>vid</td><td>l1_vid = 범위 ID</td></tr>
 *   <tr><td>VGRP</td><td>vid(= group_id)</td><td>l1_vid IN (group_vid 의 group_id = 범위 ID 인 vid)</td></tr>
 * </table>
 * 범위를 만들 수 없는 사용자(역할 없음·범위 ID 없음)는 이 객체가 없고, 조회 결과는 항상 비어 있다.
 */
@Getter
@AllArgsConstructor(staticName = "of", access = AccessLevel.PUBLIC)
public class MerchantScope {

	private final UserRole role;

	private final String scopeId;
}
