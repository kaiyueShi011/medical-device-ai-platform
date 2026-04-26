package com.medops.security.rbac;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Set;

@Service
public class RbacService {

    // 角色 → 权限集合 的静态映射（不可变，启动时确定）
    private static final Map<String, Set<Permission>> ROLE_PERMISSIONS = Map.of(
        "ADMIN", Set.of(Permission.values()),
        "ENGINEER", Set.of(
            Permission.TOOL_EXEC_READ, Permission.TOOL_EXEC_QUERY,
            Permission.TOOL_EXEC_WRITE, Permission.TICKET_CREATE,
            Permission.TICKET_UPDATE, Permission.TOOL_EXEC_HIGH_RISK,
            Permission.SERVICE_RESTART
        ),
        "OPERATOR", Set.of(
            Permission.TOOL_EXEC_READ, Permission.TOOL_EXEC_QUERY,
            Permission.TICKET_CREATE
        ),
        "VIEWER", Set.of(
            Permission.TOOL_EXEC_READ, Permission.TOOL_EXEC_QUERY
        )
    );

    /** 检查指定用户是否拥有某权限（通过 Spring Security 上下文获取角色） */
    public boolean hasPermission(String userId, Permission permission) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false; // 未认证请求拒绝所有权限
        // 从 Spring Authority 提取角色名（去掉 ROLE_ 前缀后匹配权限映射）
        String role = auth.getAuthorities().stream()
                .findFirst()
                .map(a -> a.getAuthority().replace("ROLE_", ""))
                .orElse("VIEWER"); // 无角色时降级为最低权限
        Set<Permission> permissions = ROLE_PERMISSIONS.getOrDefault(role, Set.of());
        return permissions.contains(permission);
    }

    /** 检查当前登录用户是否拥有某权限（从 SecurityContext 自动获取当前用户） */
    public boolean hasPermission(Permission permission) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        return hasPermission(auth.getName(), permission);
    }

    /**
     * 获取当前登录用户 ID（JWT Subject 字段）。
     * 未认证时返回 "anonymous"（避免 NPE，不返回 null）。
     */
    public String currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "anonymous";
    }
}
