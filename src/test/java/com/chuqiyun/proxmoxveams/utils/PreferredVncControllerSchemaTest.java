package com.chuqiyun.proxmoxveams.utils;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @Author: 星禾
 * @Description: 校验节点优先 VNC 控制器字段的新装与升级 SQL
 * @DateTime: 2026/12/6 19:00
 */
class PreferredVncControllerSchemaTest {
    @Test
    void freshInstallAndUpgradeDeclareThePreferredControllerColumn() throws Exception {
        String resourceScript = SqlUpdateLoader.readSqlScript();
        String repositoryScript = Files.readString(Path.of("SQL/script.sql"));
        String normalizedScript = resourceScript.replace("\r\n", "\n");

        assertEquals(normalizedScript, repositoryScript.replace("\r\n", "\n"));
        assertTrue(resourceScript.contains("preferred_vncnode_id int"));
        assertTrue(new SqlUpdateLoader().getSqlUpdates("build", "1.3.6_4", 1).stream()
                .anyMatch(sql -> sql.contains("add preferred_vncnode_id int")));
    }
}
