package com.chuqiyun.proxmoxveams.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chuqiyun.proxmoxveams.common.ResponseResult;
import com.chuqiyun.proxmoxveams.common.UnifiedResultCode;
import com.chuqiyun.proxmoxveams.dao.MasterDao;
import com.chuqiyun.proxmoxveams.dto.UnifiedResultDto;
import com.chuqiyun.proxmoxveams.entity.Ippool;
import com.chuqiyun.proxmoxveams.entity.Master;
import com.chuqiyun.proxmoxveams.entity.Vmhost;
import com.chuqiyun.proxmoxveams.service.IppoolService;
import com.chuqiyun.proxmoxveams.service.IpstatusService;
import com.chuqiyun.proxmoxveams.service.MasterService;
import com.chuqiyun.proxmoxveams.service.VmhostService;
import com.chuqiyun.proxmoxveams.utils.IpUtil;
import com.chuqiyun.proxmoxveams.utils.ProxmoxApiUtil;
import com.chuqiyun.proxmoxveams.utils.VmUtil;
import org.springframework.stereotype.Service;
import com.chuqiyun.proxmoxveams.dto.IpParams;
import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * (Master)表服务实现类
 *
 * @author mryunqi
 * @since 2023-06-10 01:18:18
 */
@Service("masterService")
public class MasterServiceImpl extends ServiceImpl<MasterDao, Master> implements MasterService {

    @Override
    public boolean updatePreferredVncnodeId(Integer nodeId, Integer vncnodeId) {
        if (nodeId == null || nodeId <= 0) {
            return false;
        }
        UpdateWrapper<Master> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", nodeId).set("preferred_vncnode_id", vncnodeId);
        return this.update(wrapper);
    }

    @Resource
    private IppoolService ippoolService;
    @Resource
    private IpstatusService ipstatusService;
    /**
    * @Author: mryunqi
    * @Description: 获取节点总数
    * @DateTime: 2023/11/26 21:09
    * @Return Long 节点总数
    */
    @Override
    public Long getMasterCount() {
        return this.count();
    }

    /**
    * @Author: mryunqi
    * @Description: 获取ProxmoxVE集群节点列表
    * @DateTime: 2023/6/19 20:16
    * @Params: Integer page 页数
    * @Params: Integer size 每页数据
    * @Return  Page<Master>
    */
    @Override
    public Page<Master> getMasterList(Integer page, Integer size) {
        Page<Master> masterPage = new Page<>(page, size);
        return this.page(masterPage);
    }
    /**
     * @Author: mryunqi
     * @Description: 获取ProxmoxVE集群节点列表
     * @DateTime: 2023/6/19 20:16
     * @Params: Integer page 页数
     * @Params: Integer size 每页数据
     * @Params: QueryWrapper<Master> queryWrapper 查询条件
     * @Return  Page<Master>
     */
    @Override
    public Page<Master>getMasterList(Integer page, Integer size, QueryWrapper<Master> queryWrapper) {
        Page<Master> masterPage = new Page<>(page, size);
        return this.page(masterPage,queryWrapper);
    }

    /**
    * @Author: mryunqi
    * @Description: 获取ProxmoxVE集群节点的cookie
    * @DateTime: 2023/6/20 15:09
    * @Params: Integer id 节点id
    * @Return  HashMap<String,String>
    */
    @Override
    public HashMap<String,String> getMasterCookieMap(Integer id){
        Master master = this.getById(id);
        HashMap<String, String> cookieMap = new HashMap<>();
        cookieMap.put("CSRFPreventionToken",master.getCsrfToken());
        cookieMap.put("cookie","PVEAuthCookie="+master.getTicket());
        return cookieMap;
    }

    /**
    * @Author: mryunqi
    * @Description: 获取节点磁盘名称列表
    * @DateTime: 2023/6/21 20:07
    */
    @Override
    public ArrayList<JSONObject> getDiskList(Integer id) {
        ArrayList<JSONObject> diskList = new ArrayList<>();
        if (id == null) {
            return diskList;
        }
        // 获取master
        Master master = this.getById(id);
        if (master == null || master.getNodeName() == null) {
            return diskList;
        }
        // 获取cookie
        HashMap<String, String> cookieMap = this.getMasterCookieMap(id);
        ProxmoxApiUtil proxmoxApiUtil = new ProxmoxApiUtil();
        JSONObject vmJson = proxmoxApiUtil.getNodeApi(master,cookieMap,"/nodes/"+master.getNodeName()+"/storage",new HashMap<>());
        if (vmJson == null) {
            return diskList;
        }
        JSONArray jsonArray = vmJson.getJSONArray("data");
        if (jsonArray == null) {
            return diskList;
        }
        // 将jsonArray转换为ArrayList<JSONObject>
        for (int i = 0; i < jsonArray.size(); i++) {
            JSONObject tempJsonObject = jsonArray.getJSONObject(i);
            if (tempJsonObject != null) {
                diskList.add(tempJsonObject);
            }
        }
        return diskList;
    }

    /**
    * @Author: mryunqi
    * @Description: 获取虚拟机信息
    * @DateTime: 2023/6/22 0:31
    */
    @Override
    public JSONObject getVmInfo(Integer nodeId, Integer vmid) {
        if (nodeId == null || vmid == null) {
            return null;
        }
        ProxmoxApiUtil proxmoxApiUtil = new ProxmoxApiUtil();
        Master node = this.getById(nodeId);
        if (node == null || node.getNodeName() == null || node.getNodeName().isBlank()) {
            return null;
        }
        // 获取cookie
        HashMap<String, String> authentications = getMasterCookieMap(nodeId);
        JSONObject response = proxmoxApiUtil.getNodeApi(node, authentications,
                "/nodes/" + node.getNodeName() + "/qemu/" + vmid + "/config", new HashMap<>());
        return response == null ? null : response.getJSONObject("data");
    }
    /**
    * @Author: mryunqi
    * @Description: 获取虚拟机当前状态
    * @DateTime: 2023/7/18 15:44
    * @Params: Integer nodeId 节点ID, Integer vmid 虚拟机ID
    * @Return JSONObject 虚拟机当前状态
    */
    @Override
    public JSONObject getVmStatusCurrent(Integer nodeId, Integer vmid) {
        if (nodeId == null || vmid == null) {
            return null;
        }
        ProxmoxApiUtil proxmoxApiUtil = new ProxmoxApiUtil();
        Master node = this.getById(nodeId);
        if (node == null || node.getNodeName() == null || node.getNodeName().isBlank()) {
            return null;
        }
        // 获取cookie
        HashMap<String, String> authentications = getMasterCookieMap(nodeId);
        JSONObject response = proxmoxApiUtil.getNodeApi(node, authentications,
                "/nodes/" + node.getNodeName() + "/qemu/" + vmid + "/status/current", new HashMap<>());
        return response == null ? null : response.getJSONObject("data");
    }

    /**
    * @Author: mryunqi
    * @Description: 获取所有节点id
    * @DateTime: 2023/7/14 23:33
    */
    @Override
    public ArrayList<Integer> getAllNodeIdList() {
        ArrayList<Integer> nodeIds = new ArrayList<>();
        List<Master> masters = this.list();
        for (Master master : masters) {
            nodeIds.add(master.getId());
        }
        return nodeIds;
    }

    /**
    * @Author: mryunqi
    * @Description: 获取指定节点所有虚拟机基础数据
    * @DateTime: 2023/7/19 21:47
    * @Params: Integer nodeId 节点ID
    * @Return JSONObject 虚拟机基础数据
    */
    @Override
    public JSONObject getNodeVmInfoJsonList(Integer nodeId) {
        ProxmoxApiUtil proxmoxApiUtil = new ProxmoxApiUtil();
        Master node = this.getById(nodeId);
        // 获取cookie
        HashMap<String, String> authentications = getMasterCookieMap(nodeId);
        try {
            return proxmoxApiUtil.getNodeApi(node,authentications, "/nodes/"+node.getNodeName()+"/qemu", new HashMap<>());
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 判断节点是否在线
    * @DateTime: 2023/12/6 13:42
    * @Params: Integer nodeId 节点ID
    * @Return Boolean 节点是否在线
    */
    @Override
    public Boolean isNodeOnline(Integer nodeId) {
        Master node = this.getById(nodeId);
        // 先判断数据库中节点状态是否为在线
        if (node.getStatus() != 0){
            return false;
        }
        // 获取cookie
        HashMap<String, String> authentications = getMasterCookieMap(nodeId);
        try {
            ProxmoxApiUtil proxmoxApiUtil = new ProxmoxApiUtil();
            proxmoxApiUtil.getNodeApi(node,authentications, "/nodes/"+node.getNodeName()+"/qemu", new HashMap<>());
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 更新所有节点cookie
    * @DateTime: 2023/7/20 0:51
    */
    @Override
    public void updateAllNodeCookie() {
        int i = 1;
        while (true){
            QueryWrapper<Master> queryWrapper = new QueryWrapper<>();
            queryWrapper.ne("status",2);
            // 分页获取100行节点实例
            Page<Master> page = this.getMasterList(i,100,queryWrapper);
            List<Master> nodes = page.getRecords();
            // 如果获取到的节点实例为空，则跳出循环
            if (nodes.size() == 0){
                break;
            }
            // 遍历节点实例，更新cookie
            for (Master node : nodes) {
                updateCookie(node);
            }
            // 如果当前页数等于总页数则跳出循环
            if (i == page.getPages()){
                break;
            }
            i++;
        }
    }
    
    /**
    * @Author: mryunqi
    * @Description: 更新指定节点cookie
    * @DateTime: 2023/8/4 22:08
    * @Params: Integer nodeId 节点ID
    * @Return void
    */
    @Override
    public void updateNodeCookie(Integer nodeId) {
        Master node = this.getById(nodeId);
        updateCookie(node);
    }

    private void updateCookie(Master node) {
        String url = "https://"+node.getHost()+":"+node.getPort();
        HashMap<String,String> user = new HashMap<>();
        user.put("url",url);
        user.put("username",node.getUsername());
        user.put("password",node.getPassword());
        user.put("realm",node.getRealm());
        ProxmoxApiUtil pveApi = new ProxmoxApiUtil();
        try {
            HashMap<String, String> authentications = pveApi.loginAndGetCookie(user);
            node.setTicket(authentications.get("ticket"));
            node.setCsrfToken(authentications.get("csrfToken"));
            node.setStatus(0);
            this.updateById(node);
        }catch (Exception e){
            e.printStackTrace();
            // 出现异常则将节点状态设置为离线
            node.setStatus(1);
            this.updateById(node);
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 获取虚拟机状态码
     * 0=运行中、1=已关机、2=挂起、3=恢复中、4=暂停、5=到期、6=未知
    * @DateTime: 2023/7/20 23:09
    * @Params: Integer nodeId 节点ID, Integer vmid 虚拟机ID
    * @Return Integer 虚拟机状态码
    */
    @Override
    public Integer getVmStatusCode(Integer nodeId, Integer vmid) {
        JSONObject vmStatusCurrent = this.getVmStatusCurrent(nodeId, vmid);
        if (vmStatusCurrent == null){
            return 6;
        }
        String strStatus = vmStatusCurrent.getString("status");
        // 转换为int
        int initStatus = VmUtil.getVmStatusNumByStr(strStatus);
        // 判断是否存在lock字段
        if (vmStatusCurrent.containsKey("lock")){
            // 如果为suspending，则将状态设置为2
            if ("suspending".equals(vmStatusCurrent.getString("lock"))){
                initStatus = 2;
            }
            // 如果为suspended，也为2
            if ("suspended".equals(vmStatusCurrent.getString("lock"))){
                initStatus = 2;
            }
        }
        return initStatus;
    }

    /**
    * @Author: mryunqi
    * @Description: 删除指定节点
    * @DateTime: 2023/10/22 22:44
    * @Params:  Integer nodeId 节点ID
    * @Return UnifiedResultDto<Object> 删除结果
    */
    @Override
    public UnifiedResultDto<Object> deleteNode(VmhostService vmhostService,Integer nodeId) {
        // 获取节点实例
        Master node = this.getById(nodeId);
        // 判断是否存在
        if (node == null){
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_NODE_NOT_EXIST, null);
        }
        // 获取节点下所有虚拟机
        Page<Vmhost> vmhostPage = vmhostService.selectPage(1, 1, new QueryWrapper<Vmhost>().eq("nodeid", nodeId));
        List<Vmhost> vmhostList = vmhostPage.getRecords();
        // 判断节点下是否存在虚拟机
        if (vmhostList.size() > 0){
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_NODE_HAS_VM, null);
        }
        // 删除节点
        boolean deleteNode = this.removeById(nodeId);
        if (deleteNode){
            return new UnifiedResultDto<>(UnifiedResultCode.SUCCESS, null);
        }else {
            return new UnifiedResultDto<>(UnifiedResultCode.ERROR_DELETE_VM_UNKNOWN, null);
        }
    }
    /**
     * @Author: 星禾
     * @Description: 创建NatIP池
     * @DateTime: 2023/7/20 23:09
     * @Params: Integer nodeId 节点ID, Integer vmid 虚拟机ID
     * @Return Integer 虚拟机状态码
     */
    @Override
    public Integer addNodeNatIpPool(Integer nodeId, String nataddr, String dns1, String dns2) {
        // 创建所有掩码位列表
        List<Integer> maskList = List.of(8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32);
        // 判断掩码位是否合法
        IpParams ipParams = new IpParams();
        ipParams.setPoolName("NAT池");
        ipParams.setNodeId(nodeId);
        ipParams.setDns1(dns1);
        ipParams.setDns2(dns2);
        String[] parts = nataddr.split("/");
        String ipAddress = parts[0];
        Integer mask = Integer.valueOf(parts[1]);
        ipParams.setGateway(ipAddress);
        ipParams.setMask(mask);
        if (!maskList.contains(ipParams.getMask())){
            return 0;
        }
        // 判断是否有空参数
        if(ipParams.getPoolName() == null || ipParams.getNodeId() == null || ipParams.getGateway() == null || ipParams.getMask() == null
                || ipParams.getDns1() == null || ipParams.getDns2() == null){
            return 0;
        }
        // 判断节点是否存在
        if (this.getById(ipParams.getNodeId()) == null){
            return 0;
        }
        // 判断网关是否合法
        if (!ipParams.getGateway().matches("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$")){
            return 0;
        }
        int statusId = ipstatusService.insertIpstatus(ipParams);
        if (statusId <=0){
            return 0;
        }
        ipParams.setPoolId(statusId);
        List<Ippool> ippoolList = IpUtil.getIpList(ipParams);
        // 批量插入ip池
        if (ippoolService.insertIppoolList(ippoolList)){
            return statusId;
        }else {
            return 0;
        }
    }
}

