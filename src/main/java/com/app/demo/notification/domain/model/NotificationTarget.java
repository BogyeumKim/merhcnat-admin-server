package com.app.demo.notification.domain.model;

/** 알림을 누르면 이동할 대상(예: 결제 상세, 공지) */
public record NotificationTarget(NotificationTargetType type, String id) {
}
