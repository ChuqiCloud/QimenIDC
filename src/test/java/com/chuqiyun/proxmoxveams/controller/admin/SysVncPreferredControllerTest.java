package com.chuqiyun.proxmoxveams.controller.admin;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.chuqiyun.proxmoxveams.common.ResponseResult;
import com.chuqiyun.proxmoxveams.entity.Master;
import com.chuqiyun.proxmoxveams.entity.Vncnode;
import com.chuqiyun.proxmoxveams.service.MasterService;
import com.chuqiyun.proxmoxveams.service.VncnodeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @Author: 星禾
 * @Description: 验证 VNC 控制器选项接口与节点优先控制器设置校验
 * @DateTime: 2026/12/6 19:00
 */
class SysVncPreferredControllerTest {
    private SysVncController controller;
    private VncnodeService vncnodeService;
    private MasterService masterService;

    @BeforeEach
    void setUp() {
        controller = new SysVncController();
        vncnodeService = mock(VncnodeService.class);
        masterService = mock(MasterService.class);
        ReflectionTestUtils.setField(controller, "vncnodeService", vncnodeService);
        ReflectionTestUtils.setField(controller, "masterService", masterService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void controllerPickerReturnsAllOptionsWithoutProxySourceConfiguration() throws Exception {
        Vncnode option = new Vncnode();
        option.setId(9);
        option.setName("出口控制器");
        option.setHost("192.0.2.9");
        option.setDomain("relay.example.com");
        option.setStatus(0);
        option.setProxySourceIps("198.51.100.0/24");
        Vncnode disabledOption = new Vncnode();
        disabledOption.setId(10);
        disabledOption.setName("停用控制器");
        disabledOption.setStatus(1);
        when(vncnodeService.list(any(QueryWrapper.class))).thenReturn(List.of(option, disabledOption));

        ResponseResult<Object> response = controller.getVncNodeList();

        assertEquals(ResponseResult.RespCode.OK.getCode(), response.getCode());
        List<Map<String, Object>> options = (List<Map<String, Object>>) response.getData();
        assertEquals(2, options.size());
        Map<String, Object> item = options.get(0);
        assertEquals(9, item.get("id"));
        assertEquals("relay.example.com", item.get("domain"));
        assertFalse(item.containsKey("proxySourceIps"));
        assertEquals(1, options.get(1).get("status"));
        verify(vncnodeService).list(any(QueryWrapper.class));
    }

    @Test
    void enabledControllerCanBeAssignedAndExplicitNullClearsIt() throws Exception {
        Master node = new Master();
        node.setId(4);
        node.setPreferredVncnodeId(null);
        Vncnode selected = new Vncnode();
        selected.setId(9);
        selected.setStatus(0);
        when(masterService.getById(4)).thenReturn(node);
        when(vncnodeService.getById(9)).thenReturn(selected);
        when(masterService.updatePreferredVncnodeId(4, 9)).thenReturn(true);
        when(masterService.updatePreferredVncnodeId(4, null)).thenReturn(true);

        JSONObject assign = new JSONObject();
        assign.put("nodeId", 4);
        assign.put("preferredVncnodeId", 9);
        assertEquals(ResponseResult.RespCode.OK.getCode(), controller.updateNodeVncController(assign).getCode());

        node.setPreferredVncnodeId(9);
        JSONObject clear = new JSONObject();
        clear.put("nodeId", 4);
        clear.put("preferredVncnodeId", null);
        assertEquals(ResponseResult.RespCode.OK.getCode(), controller.updateNodeVncController(clear).getCode());

        verify(masterService).updatePreferredVncnodeId(4, 9);
        verify(masterService).updatePreferredVncnodeId(4, null);
    }

    @Test
    void disabledOrUnknownControllerCannotBecomeNodePreference() throws Exception {
        Master node = new Master();
        node.setId(4);
        Vncnode disabled = new Vncnode();
        disabled.setId(9);
        disabled.setStatus(1);
        when(masterService.getById(4)).thenReturn(node);
        when(vncnodeService.getById(9)).thenReturn(disabled);

        JSONObject body = new JSONObject();
        body.put("nodeId", 4);
        body.put("preferredVncnodeId", 9);

        assertEquals(ResponseResult.RespCode.DATA_ERROR.getCode(), controller.updateNodeVncController(body).getCode());
        verify(masterService, never()).updatePreferredVncnodeId(eq(4), any());
    }
}
