package com.chuqiyun.proxmoxveams.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chuqiyun.proxmoxveams.entity.Vncinfo;
import com.chuqiyun.proxmoxveams.entity.Vncnode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @Author: 星禾
 * @Description: 验证节点优先 VNC 控制器越过分页进入候选并优先返回地址
 * @DateTime: 2026/12/6 19:00
 */
class VncServicePreferredControllerTest {
    @Test
    void preferredControllerOutsideCurrentPageIsAddedBeforePagedControllers() {
        Vncnode firstPage = controller(1, "默认域名控制器", "relay.example.com", "192.0.2.1");
        Vncnode preferred = controller(88, "指定控制器", null, "198.51.100.88");

        List<Vncnode> candidates = VncServiceImpl.collectVncCandidates(List.of(firstPage), preferred);

        assertEquals(List.of(88, 1), candidates.stream().map(Vncnode::getId).toList());
    }

    @Test
    void preferredControllerAddressComesBeforeDomainAddress() {
        VncServiceImpl service = new VncServiceImpl();
        Vncnode domainController = controller(1, "域名优先控制器", "relay.example.com", "192.0.2.1");
        Vncnode preferredController = controller(2, "指定控制器", null, "198.51.100.2");
        Page<Vncnode> page = new Page<>(1, 5);
        page.setRecords(List.of(domainController, preferredController));
        Vncinfo vncinfo = new Vncinfo();
        vncinfo.setUsername("vm-100");

        var result = service.getVncUrlMap(vncinfo, page, 2);

        assertEquals(List.of("指定控制器", "域名优先控制器"), new ArrayList<>(result.keySet()));
        assertTrue(result.get("指定控制器").startsWith("https://198.51.100.2:6080/"));
        assertTrue(result.get("域名优先控制器").startsWith("https://relay.example.com/"));
    }

    @Test
    void missingPreferredControllerKeepsExistingDomainFirstBehavior() {
        VncServiceImpl service = new VncServiceImpl();
        Vncnode domainController = controller(1, "域名控制器", "relay.example.com", "192.0.2.1");
        Vncnode ipController = controller(2, "IP控制器", null, "198.51.100.2");
        Page<Vncnode> page = new Page<>(1, 5);
        page.setRecords(List.of(ipController, domainController));
        Vncinfo vncinfo = new Vncinfo();
        vncinfo.setUsername("vm-100");

        var result = service.getVncUrlMap(vncinfo, page, null);

        assertEquals(List.of("域名控制器", "IP控制器"), new ArrayList<>(result.keySet()));
    }

    private Vncnode controller(int id, String name, String domain, String host) {
        Vncnode node = new Vncnode();
        node.setId(id);
        node.setName(name);
        node.setDomain(domain);
        node.setHost(host);
        node.setStatus(0);
        return node;
    }
}
