package com.chuqiyun.proxmoxveams.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.chuqiyun.proxmoxveams.dao.MasterDao;
import com.chuqiyun.proxmoxveams.entity.Master;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @Author: 星禾
 * @Description: 验证 PVE 节点优先 VNC 控制器可设置和清空
 * @DateTime: 2026/12/6 19:00
 */
class MasterPreferredVncnodePersistenceTest {
    private SqlSession session;
    private MasterDao mapper;
    private MasterServiceImpl service;
    private JdbcTemplate jdbc;
    private final Integer nodeId = 1;

    @BeforeEach
    void setUp() throws Exception {
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:mem:master_vnc_preference_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("create table master (id int primary key, "
                + "preferred_vncnode_id int null)");
        jdbc.update("insert into master (id, preferred_vncnode_id) values (?, null)", nodeId);
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(MasterDao.class);
        MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(configuration);
        session = factory.getObject().openSession(true);
        mapper = session.getMapper(MasterDao.class);
        service = new MasterServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
    }

    @AfterEach
    void tearDown() {
        if (session != null) {
            session.close();
        }
    }

    @Test
    void preferenceUpdateCanSetAndClearSqlNull() {
        assertTrue(service.updatePreferredVncnodeId(nodeId, 88));
        assertEquals(88, jdbc.queryForObject("select preferred_vncnode_id from master where id = ?", Integer.class, nodeId));

        assertTrue(service.updatePreferredVncnodeId(nodeId, null));
        assertNull(jdbc.queryForObject("select preferred_vncnode_id from master where id = ?", Integer.class, nodeId));
    }
}
