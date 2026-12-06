package com.chuqiyun.proxmoxveams.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chuqiyun.proxmoxveams.common.UnifiedLogger;
import com.chuqiyun.proxmoxveams.common.UnifiedResultCode;
import com.chuqiyun.proxmoxveams.dto.UnifiedResultDto;
import com.chuqiyun.proxmoxveams.dto.VncInfoDto;
import com.chuqiyun.proxmoxveams.entity.*;
import com.chuqiyun.proxmoxveams.service.*;
import com.chuqiyun.proxmoxveams.utils.ClientApiUtil;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * @author mryunqi
 * @date 2023/11/24
 */
@Service("vncService")
public class VncServiceImpl implements VncService {
    @Resource
    private VncnodeService vncnodeService;
    @Resource
    private VncinfoService vncinfoService;
    @Resource
    private VncdataService vncdataService;
    @Resource
    private VmhostService vmhostService;
    @Resource
    private MasterService masterService;
    @Resource
    private ConfigService configService;

    /**
    * @Author: mryunqi
    * @Description: 获取虚拟机的VNC连接信息
    * @DateTime: 2023/11/24 16:43
    * @Params: Long hostId 虚拟机ID Integer page 当前页 Integer limit 每页条数
    * @Return UnifiedResultDto<Object> 统一返回结果
    */
    @Override
    public UnifiedResultDto<Object> getVncInfo(Long hostId, Integer page, Integer limit) {
        // 获取虚拟机信息
        Vmhost vmhost = vmhostService.getById(hostId);
        // 如果虚拟机不存在
//        if (vmhost == null){
//            // 将vmHostId作为为vmid
//            vmhost = vmhostService.getVmhostByVmId(Math.toIntExact(hostId));
//        }
        // 判空
        if (vmhost == null){
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_VM_NOT_EXIST, null);
        }

        // 判断虚拟机是否为禁用状态
        if (vmhost.getStatus() == 4){
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_VM_IS_DISABLED, null);
        }

        // 判断虚拟机是否为开机状态
        if (vmhost.getStatus() != 0){
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_VM_IS_NOT_RUNNING, null);
        }
        Master node = masterService.getById(vmhost.getNodeid());
        // 判空
        if (node == null){
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_NODE_NOT_EXIST, null);
        }

        // 分页获取激活状态的VNC控制器节点
        QueryWrapper<Vncnode> vncnodeQueryWrapper = new QueryWrapper<>();
        vncnodeQueryWrapper.eq("status", 0);
        Page<Vncnode> vncnodePage = vncnodeService.selectVncnodePage(page, limit, vncnodeQueryWrapper);
        Vncnode preferredVncnode = null;
        if (node.getPreferredVncnodeId() != null) {
            Vncnode configured = vncnodeService.getById(node.getPreferredVncnodeId());
            if (configured != null && Integer.valueOf(0).equals(configured.getStatus())) {
                preferredVncnode = configured;
            }
        }
        List<Vncnode> controllerCandidates = collectVncCandidates(
                vncnodePage == null ? Collections.emptyList() : vncnodePage.getRecords(), preferredVncnode);
        if (controllerCandidates.isEmpty()) {
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_VNC_NODE_NOT_EXIST, null);
        }
        if (vncnodePage == null) {
            vncnodePage = new Page<>(page == null ? 1 : page, limit == null ? controllerCandidates.size() : limit);
            vncnodePage.setTotal(controllerCandidates.size());
        }

        // 获取虚拟机VNC连接信息
        Vncinfo vncinfo = vncinfoService.selectVncinfoByHostId(Long.valueOf(vmhost.getId()));
        // 判空
        if (vncinfo == null){
            // 创建虚拟机VNC连接信息
            vncinfo = new Vncinfo();
            vncinfo.setHostId(Long.valueOf(vmhost.getId()));
            vncinfo.setVmid(Long.valueOf(vmhost.getVmid()));
            String nodeHost = trimUrlHost(node.getHost());
            vncinfo.setHost(nodeHost == null ? node.getHost() : nodeHost);
            vncinfo.setPort(this.calculateVncPort(vncinfo.getHost()));
            vncinfo.setUsername(vmhost.getHostname());
            vncinfo.setPassword(vmhost.getPassword());
            vncinfoService.addVncinfo(vncinfo);
        } else {
            refreshVncInfoIfChanged(vncinfo, vmhost, node);
        }

        // 获取虚拟机VNC连接数据
        Vncdata vncdata = vncdataService.selectVncdataByVncinfoIdAndStatusOk(Long.valueOf(vncinfo.getId()));
        vncdata = expireInvalidVncData(vncinfo, vncdata);
        // 判空
        int vncExpiryTime = configService.getVncExpire(); // 分钟
        String token = configService.getToken();
        String vncHost = trimUrlHost(vncinfo.getHost());
        if (vncHost == null) {
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_CREATE_VNC_CONNECTION, null);
        }
        if (!vncHost.equals(vncinfo.getHost())) {
            vncinfo.setHost(vncHost);
            vncinfoService.updateVncinfo(vncinfo);
        }
        if (vncdata == null){
            long nowTime = System.currentTimeMillis();
            long expiryTime = nowTime + (long) vncExpiryTime * 60 * 1000;
            vncdata = new Vncdata();
            vncdata.setVncId(Long.valueOf(vncinfo.getId()));
            vncdata.setHostId(vmhost.getId());
            vncdata.setNodeId(node.getId());
            vncdata.setPort(vncinfo.getPort());
            vncdata.setStatus(0);
            vncdata.setCreateDate(nowTime);
            vncdata.setExpirationTime(expiryTime);
            vncdataService.addVncdata(vncdata);
            // 与被控通讯创建VNC连接
            Boolean consoleResult = ClientApiUtil.createVncService(vncHost,token,vmhost.getVmid(),vncinfo.getPort(),vncinfo.getUsername(),vncinfo.getPassword(),node.getControllerPort(),vncHost,vncExpiryTime);
            if (!consoleResult){
                vncdata.setStatus(1);
                vncdataService.updateVncdata(vncdata);
                return new UnifiedResultDto<>(UnifiedResultCode.ERROR_CREATE_VNC_CONNECTION, null);
            }
        } else if (!ensureVncProcess(vncinfo, node, token, vncExpiryTime)) {
            vncdata.setStatus(1);
            vncdataService.updateVncdata(vncdata);
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_CREATE_VNC_CONNECTION, null);
        }
        List<Vncnode> availableNodes = new ArrayList<>();
        for (Vncnode vncnode : controllerCandidates) {
            if (syncVncNode(vncinfo, vncnode, token, vncExpiryTime)) {
                availableNodes.add(vncnode);
            }
        }
        if (availableNodes.isEmpty()) {
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_CREATE_VNC_CONNECTION, null);
        }
        vncnodePage.setRecords(availableNodes);
        List<Object> vncInfoList = new ArrayList<>();
        HashMap<String,String> vncUrlMap = this.getVncUrlMap(vncinfo,vncnodePage,node.getPreferredVncnodeId());
        vncInfoList.add(vncUrlMap);
        VncInfoDto vncInfoDto = new VncInfoDto();
        vncInfoDto.setTotal(vncnodePage.getTotal());
        vncInfoDto.setCurrent(vncnodePage.getCurrent());
        vncInfoDto.setPages(vncnodePage.getPages());
        vncInfoDto.setSize(vncnodePage.getSize());
        vncInfoDto.setRecords(vncInfoList);
        return new UnifiedResultDto<>(UnifiedResultCode.SUCCESS, vncInfoDto);
    }

    private boolean ensureVncProcess(Vncinfo vncinfo, Master node, String token, int vncExpiryTime) {
        String vncHost = trimUrlHost(vncinfo.getHost());
        String nodeHost = trimUrlHost(node.getHost());
        if (vncHost == null || nodeHost == null || vncinfo.getPort() == null || vncinfo.getVmid() == null) {
            return false;
        }
        return ClientApiUtil.ensureVncService(nodeHost, token, Math.toIntExact(vncinfo.getVmid()), vncinfo.getPort(),
                vncinfo.getUsername(), vncinfo.getPassword(), node.getControllerPort(), vncHost, vncExpiryTime);
    }

    /**
    * @Author: mryunqi
    * @Description: 生成VNC连接url地址
    * @DateTime: 2023/11/24 20:57
    * @Params: [vncinfo, vncnodePage]
    * @Return
    */
    @Override
    public HashMap<String,String> getVncUrlMap(Vncinfo vncinfo, Page<Vncnode> vncnodePage) {
        return getVncUrlMap(vncinfo, vncnodePage, null);
    }

    HashMap<String,String> getVncUrlMap(Vncinfo vncinfo, Page<Vncnode> vncnodePage,
                                        Integer preferredVncnodeId) {
        HashMap<String,String> map = new LinkedHashMap<>();
        List<Vncnode> records = new ArrayList<>(vncnodePage.getRecords());
        records.sort(Comparator
                .comparing((Vncnode controller) -> Objects.equals(controller.getId(), preferredVncnodeId)).reversed()
                .thenComparing(Comparator.comparing(this::hasVncDomain).reversed()));
        for (Vncnode vncnode : records) {
            String pageHost = getVncPageHost(vncnode);
            String websocketToken = buildVncProxyToken(vncnode);
            String url = "https://" + pageHost + "/vnc.html"
                    + "?token=" + encodeUrlParam(websocketToken)
                    + "&encrypt=1"
                    + "&path=" + encodeUrlParam("websockify?token=" + vncinfo.getUsername());
            map.put(vncnode.getName(),url);
        }
        return map;
    }

    static List<Vncnode> collectVncCandidates(List<Vncnode> pagedNodes, Vncnode preferredVncnode) {
        Map<Integer, Vncnode> nodes = new LinkedHashMap<>();
        if (preferredVncnode != null && preferredVncnode.getId() != null
                && Integer.valueOf(0).equals(preferredVncnode.getStatus())) {
            nodes.put(preferredVncnode.getId(), preferredVncnode);
        }
        if (pagedNodes != null) {
            for (Vncnode controller : pagedNodes) {
                if (controller != null && controller.getId() != null
                        && Integer.valueOf(0).equals(controller.getStatus())) {
                    nodes.putIfAbsent(controller.getId(), controller);
                }
            }
        }
        return new ArrayList<>(nodes.values());
    }

    private boolean hasVncDomain(Vncnode vncnode) {
        String domain = trimUrlHost(vncnode.getDomain());
        return isDomainName(domain);
    }

    private boolean isDomainName(String value) {
        if (value == null) {
            return false;
        }
        String host = value;
        int slashIndex = host.indexOf("/");
        if (slashIndex >= 0) {
            host = host.substring(0, slashIndex);
        }
        int colonIndex = host.indexOf(":");
        if (colonIndex >= 0) {
            host = host.substring(0, colonIndex);
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            return false;
        }
        if (!host.contains(".")) {
            return false;
        }
        if (host.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
            return false;
        }
        return host.matches("(?i).*[a-z].*");
    }

    private String getVncPageHost(Vncnode vncnode) {
        String host = trimUrlHost(vncnode.getHost());
        String domain = trimUrlHost(vncnode.getDomain());
        if (domain != null && !domain.equals(host)) {
            return domain;
        }
        return formatHostWithPort(host, 6080);
    }

    private String formatHostWithPort(String host, int port) {
        if (host == null) {
            return ":" + port;
        }
        if (host.contains(":") && !host.startsWith("[")) {
            return "[" + host + "]:" + port;
        }
        return host + ":" + port;
    }

    private String trimUrlHost(String value) {
        if (value == null) {
            return null;
        }
        String result = value.trim();
        if (result.startsWith("http://")) {
            result = result.substring("http://".length());
        } else if (result.startsWith("https://")) {
            result = result.substring("https://".length());
        }
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result.isEmpty() ? null : result;
    }

    private String buildVncProxyToken(Vncnode vncnode) {
        String host = trimUrlHost(vncnode.getHost());
        String domain = trimUrlHost(vncnode.getDomain());
        if (domain != null && !domain.equals(host)) {
            return buildLegacyVncToken(domain, 443);
        }
        return buildLegacyVncToken(host, 6080);
    }

    private String encodeUrlParam(String value) {
        if (value == null) {
            return "";
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String buildLegacyVncToken(String host, Integer port) {
        JSONObject tokenJson = new JSONObject();
        tokenJson.put("host", host);
        tokenJson.put("port", port);
        return Base64.getEncoder().encodeToString(tokenJson.toJSONString().getBytes(StandardCharsets.UTF_8));
    }

    private void refreshVncInfoIfChanged(Vncinfo vncinfo, Vmhost vmhost, Master node) {
        String currentHost = trimUrlHost(node.getHost());
        String vncHost = trimUrlHost(vncinfo.getHost());
        boolean changed = false;
        if (currentHost != null && !currentHost.equals(vncHost)) {
            changed = true;
        }
        if (vmhost.getVmid() != null && !Long.valueOf(vmhost.getVmid()).equals(vncinfo.getVmid())) {
            changed = true;
        }
        if (vmhost.getHostname() != null && !vmhost.getHostname().equals(vncinfo.getUsername())) {
            changed = true;
        }
        if (vmhost.getPassword() != null && !vmhost.getPassword().equals(vncinfo.getPassword())) {
            changed = true;
        }
        if (!changed) {
            return;
        }

        invalidateCurrentVncData(vncinfo, node);

        if (currentHost != null && !currentHost.equals(vncHost)) {
            vncinfo.setHost(currentHost);
            vncinfo.setPort(this.calculateVncPort(currentHost));
        }
        vncinfo.setVmid(Long.valueOf(vmhost.getVmid()));
        vncinfo.setUsername(vmhost.getHostname());
        vncinfo.setPassword(vmhost.getPassword());
        vncinfoService.updateVncinfo(vncinfo);
    }

    private Vncdata expireInvalidVncData(Vncinfo vncinfo, Vncdata vncdata) {
        if (vncdata == null) {
            return null;
        }
        long nowTime = System.currentTimeMillis();
        if (vncdata.getExpirationTime() == null || vncdata.getExpirationTime() <= nowTime) {
            vncdata.setStatus(1);
            vncdataService.updateVncdata(vncdata);
            return null;
        }
        if (vncdata.getPort() == null || !vncdata.getPort().equals(vncinfo.getPort())) {
            vncdata.setStatus(1);
            vncdataService.updateVncdata(vncdata);
            return null;
        }
        return vncdata;
    }

    private void invalidateCurrentVncData(Vncinfo vncinfo, Master node) {
        Vncdata currentVncdata = vncdataService.selectVncdataByVncinfoIdAndStatusOk(Long.valueOf(vncinfo.getId()));
        if (currentVncdata == null) {
            return;
        }

        try {
            String token = configService.getToken();
            String oldHost = trimUrlHost(vncinfo.getHost());
            Integer oldPort = currentVncdata.getPort() == null ? vncinfo.getPort() : currentVncdata.getPort();
            if (oldHost != null && oldPort != null) {
                ClientApiUtil.stopVncService(oldHost, token, oldPort, node.getControllerPort());
            }
        } catch (Exception e) {
            UnifiedLogger.warn(UnifiedLogger.LogType.SYSTEM, "Stop old VNC service failed when node host changed: " + e.getMessage());
        }

        currentVncdata.setStatus(1);
        vncdataService.updateVncdata(currentVncdata);
    }

    /**
    * @Author: mryunqi
    * @Description: 所用VNC控制器同步VNC连接信息
    * @DateTime: 2023/11/24 20:39
    * @Params: vncinfo VNC连接信息
    * @Return void
    */
    @Override
    public void syncVncInfo(Vncinfo vncinfo) {
        // 分页获取激活状态的VNC控制器节点
        QueryWrapper<Vncnode> vncnodeQueryWrapper = new QueryWrapper<>();
        vncnodeQueryWrapper.eq("status", 0);
        String token = configService.getToken();
        int vncExpiryTime = configService.getVncExpire(); // 分钟
        int page = 1;
        int limit = 100;
        while (true){
            Page<Vncnode> vncnodePage = vncnodeService.selectVncnodePage(page, limit, vncnodeQueryWrapper);
            // 判空
            if (vncnodePage == null || vncnodePage.getRecords().size() == 0){
                break;
            }
            // 遍历同步VNC连接信息
            for (Vncnode vncnode : vncnodePage.getRecords()) {
                syncVncNode(vncinfo, vncnode, token, vncExpiryTime);
            }
            // 判断是否为最后一页
            if (vncnodePage.getPages() == page){
                break;
            }
            page++;
        }
    }

    private boolean syncVncNode(Vncinfo vncinfo, Vncnode vncnode, String token, int expiryMinutes) {
        String host = trimUrlHost(vncnode.getHost());
        if (host == null || vncnode.getPort() == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(ClientApiUtil.importVncService(host, token,
                    Math.toIntExact(vncinfo.getVmid()), vncinfo.getPort(), vncinfo.getUsername(),
                    vncinfo.getPassword(), vncnode.getPort(), vncinfo.getHost(), expiryMinutes));
        } catch (Exception e) {
            UnifiedLogger.warn(UnifiedLogger.LogType.SYSTEM,
                    "Sync VNC info to node failed: {}:{}", host, vncnode.getPort());
            return false;
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 计算vnc端口
    * @DateTime: 2023/11/24 18:21
    * @Params: host 节点IP
    * @Return Integer 返回未被使用的端口
    */
    @Override
    public Integer calculateVncPort(String host) {
        // 获取所有指定host的VNC配置信息
        QueryWrapper<Vncinfo> vncinfoQueryWrapper = new QueryWrapper<>();
        vncinfoQueryWrapper.eq("host", host);
        int page = 1;
        int limit = 100;
        List<Integer> vncPorts = new ArrayList<>();
        while (true){
            Page<Vncinfo> vncinfoPage = vncinfoService.selectVncinfoPage(page, limit, vncinfoQueryWrapper);
            // 判空
            if (vncinfoPage == null || vncinfoPage.getRecords().size() == 0){
                break;
            }
            // 获取VNC端口
            for (Vncinfo vncinfo : vncinfoPage.getRecords()) {
                vncPorts.add(vncinfo.getPort());
            }
            page++;
        }
        // 将端口列表排序
        Collections.sort(vncPorts);
        // 返回未被使用的端口
        return findUnusedPort(vncPorts);
    }

    /**
    * @Author: mryunqi
    * @Description: 查找未被使用的端口
    * @DateTime: 2023/11/24 18:46
    * @Params: usedPorts 已被使用的端口列表
    * @Return  Integer 返回未被使用的端口
    */
    private int findUnusedPort(List<Integer> usedPorts) {
        int minPort = 59000; // 如果数据库中的端口为空，则从59000开始
        int maxPort = 65535; // 最大端口号

        for (int port : usedPorts) {
            if (port > minPort) {
                // 找到第一个未被使用的端口
                return minPort;
            }
            minPort = port + 1;
        }

        // 如果列表中的端口都被使用，返回下一个可用的端口
        return (minPort <= maxPort) ? minPort : -1; // 返回 -1 表示没有可用端口
    }

    public boolean resetVmVncPassword(Integer vmHostId,String newPassword) {
        // 获取虚拟机VNC连接信息
        Vncinfo currentVncinfo = vncinfoService.selectVncinfoByHostId(Long.valueOf(vmHostId));
        // 如果虚拟机没有vnc信息
        if (currentVncinfo != null){
            currentVncinfo.setPassword(newPassword);
            // 修改vnc密码
            if (vncinfoService.updateVncinfo(currentVncinfo)){
                Vncinfo vncinfo = vncinfoService.selectVncinfoByHostId(Long.valueOf(vmHostId));
                // 判空
                if (vncinfo != null){
                    Vncdata vncdata = vncdataService.selectVncdataByVncinfoIdAndStatusOk(Long.valueOf(vncinfo.getId()));
                    // 判空
                    if (vncdata != null){
                        vncdata.setStatus(1);
                        vncdataService.updateVncdata(vncdata);
                        return true;
                    }
                }
                return true;
            }
        }
        return false;
    }

    /**
    * @Author: mryunqi
    * @Description: 二分查找未被使用的端口
    * @DateTime: 2023/11/24 18:46
    */
    /*private int findUnusedPort(List<Integer> usedPorts) {
        int minPort = 59000; // 如果数据库中的端口为空，则从59000开始
        int maxPort = 65535; // 最大端口号

        int low = 0;
        int high = usedPorts.size() - 1;

        while (low <= high) {
            int mid = low + (high - low) / 2;
            int midVal = usedPorts.get(mid);

            if (midVal > minPort) {
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }

        // low现在是第一个大于minPort的索引
        // 如果列表中的端口都被使用，返回下一个可用的端口
        return (low <= usedPorts.size() - 1) ? usedPorts.get(low) : (minPort <= maxPort) ? minPort : -1;
    }*/

}
