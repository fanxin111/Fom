package com.example.processqa.dashscope;

/**
 * 解析 DashScope API Key：优先 Spring 配置，其次进程环境变量。
 */
public final class DashScopeApiKeys {

    private DashScopeApiKeys() {
    }

    public static String resolveConfiguredOrEnv(String fromSpring) {
        if (fromSpring != null) {
            String t = fromSpring.trim();
            if (!t.isEmpty()) {
                return t;
            }
        }
        String env = System.getenv("DASHSCOPE_API_KEY");
        if (env != null) {
            String t = env.trim();
            if (!t.isEmpty()) {
                return t;
            }
        }
        return "";
    }
}
