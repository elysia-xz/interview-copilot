package com.interviewcopilot.bootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 启动前置检查：确保 {@code ${app.data-dir}/data} 存在（TASK-007）。
 *
 * <p>在容器刷新前执行，避免 Hikari 因目录缺失而抛出难以理解的 SQLite 错误。
 * 创建失败时抛出 {@link IllegalStateException}（携带 {@code DB_MIGRATION_FAILED} 语义的说明），
 * 应用拒绝启动——不产生"半初始化"的数据库。
 *
 * <p>注册方式：{@code META-INF/spring.factories}。
 */
public class DataDirectoryEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String DATA_DIR_PROPERTY = "app.data-dir";
    static final String DATA_SUBDIR = "data";
    static final String DB_FILE = "interview-copilot.db";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String raw = environment.getProperty(DATA_DIR_PROPERTY);
        if (raw == null || raw.isBlank()) {
            raw = "./.local-data";
        }

        Path dataRoot = Paths.get(raw).toAbsolutePath().normalize();
        Path dataDir = dataRoot.resolve(DATA_SUBDIR);

        try {
            Files.createDirectories(dataDir);
        } catch (IOException ex) {
            throw new IllegalStateException(
                    "DB_MIGRATION_FAILED: 无法创建数据目录 " + dataDir
                            + "，请检查 ICP_DATA_DIR 是否指向可写目录。原因：" + ex.getMessage(),
                    ex);
        }

        if (!Files.isWritable(dataDir)) {
            throw new IllegalStateException(
                    "DB_MIGRATION_FAILED: 数据目录不可写 " + dataDir + "，请检查目录权限。");
        }
    }

    /** 数据库文件绝对路径（供健康检查/诊断使用）。 */
    public static Path databaseFile(Path dataRoot) {
        return dataRoot.toAbsolutePath().normalize().resolve(DATA_SUBDIR).resolve(DB_FILE);
    }

    @Override
    public int getOrder() {
        // 在 config data（application.yml）加载之后执行，才能读到 app.data-dir
        return Ordered.LOWEST_PRECEDENCE - 10;
    }
}
