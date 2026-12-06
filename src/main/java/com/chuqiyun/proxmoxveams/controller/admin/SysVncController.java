package com.chuqiyun.proxmoxveams.controller.admin;

import com.alibaba.fastjson2.JSONObject;
import com.chuqiyun.proxmoxveams.annotation.AdminApiCheck;
import com.chuqiyun.proxmoxveams.common.ResponseResult;
import com.chuqiyun.proxmoxveams.common.UnifiedResultCode;
import com.chuqiyun.proxmoxveams.common.exception.UnauthorizedException;
import com.chuqiyun.proxmoxveams.dto.UnifiedResultDto;
import com.chuqiyun.proxmoxveams.entity.Vmhost;
import com.chuqiyun.proxmoxveams.entity.Master;
import com.chuqiyun.proxmoxveams.entity.Vncinfo;
import com.chuqiyun.proxmoxveams.entity.Vncnode;
import com.chuqiyun.proxmoxveams.service.VmhostService;
import com.chuqiyun.proxmoxveams.service.MasterService;
import com.chuqiyun.proxmoxveams.service.VncService;
import com.chuqiyun.proxmoxveams.service.VncinfoService;
import com.chuqiyun.proxmoxveams.service.VncnodeService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

/**
 * @author mryunqi
 * @date 2023/11/22
 */
@RestController
@RequestMapping("/{adminPath}")
public class SysVncController {
    @Resource
    private VncnodeService vncnodeService;
    @Resource
    private VncService vncService;
    @Resource
    private VmhostService vmhostService;
    @Resource
    private VncinfoService vncinfoService;
    @Resource
    private MasterService masterService;
    /**
    * @Author: mryunqi
    * @Description: 增加vnc控制器节点
    * @DateTime: 2023/11/23 15:21
    */
    @AdminApiCheck
    @PostMapping(value = "/addVncNode")
    public ResponseResult<Object> addVncNode(@RequestBody Vncnode vncnode) throws UnauthorizedException {
        long createTime = System.currentTimeMillis();
        vncnode.setCreateDate(createTime);
        try {
            if (vncnodeService.addVncnode(vncnode)) {
                return ResponseResult.ok("添加成功");
            }
            return ResponseResult.fail("添加失败");
        } catch (IllegalArgumentException e) {
            return ResponseResult.fail(ResponseResult.RespCode.VALID_DATA_ERROR, e.getMessage());
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 删除vnc控制器节点
    * @DateTime: 2023/11/23 16:40
    */
    @AdminApiCheck
    @DeleteMapping(value = "/deleteVncNode")
    public ResponseResult<Object> deleteVncNode(@RequestParam(name="id") Long id) throws UnauthorizedException {
        if (vncnodeService.deleteVncnode(id)) {
            return ResponseResult.ok("删除成功");
        }
        else {
            return ResponseResult.fail("删除失败");
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 修改vnc控制器节点
    * @DateTime: 2023/11/23 16:41
    */
    @AdminApiCheck
    @RequestMapping(value = "/updateVncNode", method = {RequestMethod.POST, RequestMethod.PUT})
    public ResponseResult<Object> updateVncNode(@RequestBody Vncnode vncnode) throws UnauthorizedException {
        try {
            if (vncnodeService.updateVncnode(vncnode)) {
                return ResponseResult.ok("修改成功");
            }
            return ResponseResult.fail("修改失败");
        } catch (IllegalArgumentException e) {
            return ResponseResult.fail(ResponseResult.RespCode.VALID_DATA_ERROR, e.getMessage());
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 分页查询vnc控制器节点
    * @DateTime: 2023/11/23 16:42
    */
    @AdminApiCheck
    @GetMapping(value = "/selectVncNodePage")
    public ResponseResult<Object> selectVncNodePage(@RequestParam(name = "page",defaultValue = "1") Integer page,
                                                    @RequestParam(name = "size",defaultValue = "20") Integer size) throws UnauthorizedException {
        return ResponseResult.ok(vncnodeService.selectVncnodePage(page, size));
    }

    /** 返回所有启用中的 VNC 控制器，供节点优先控制器选择。 */
    @AdminApiCheck
    @GetMapping("/getVncNodeList")
    public ResponseResult<Object> getVncNodeList() throws UnauthorizedException {
        QueryWrapper<Vncnode> query = new QueryWrapper<>();
        query.orderByAsc("id");
        List<Map<String, Object>> options = new ArrayList<>();
        for (Vncnode vncnode : vncnodeService.list(query)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", vncnode.getId());
            item.put("name", vncnode.getName());
            item.put("host", vncnode.getHost());
            item.put("domain", vncnode.getDomain());
            item.put("port", vncnode.getPort());
            item.put("protocol", vncnode.getProtocol());
            item.put("proxy", vncnode.getProxy());
            item.put("status", vncnode.getStatus());
            options.add(item);
        }
        return ResponseResult.ok(options);
    }

    /** 为一个 PVE 节点设置或清除优先 VNC 控制器。 */
    @AdminApiCheck
    @PostMapping("/updateNodeVncController")
    public ResponseResult<Object> updateNodeVncController(@RequestBody JSONObject params)
            throws UnauthorizedException {
        if (params == null || !params.containsKey("nodeId")
                || !params.containsKey("preferredVncnodeId")) {
            return ResponseResult.fail(ResponseResult.RespCode.DATA_ERROR.getCode(),
                    "必须提供 nodeId 和 preferredVncnodeId（null 表示清除）");
        }
        Integer nodeId = parseExactInteger(params.get("nodeId"));
        Object rawVncnodeId = params.get("preferredVncnodeId");
        Integer vncnodeId = rawVncnodeId == null ? null : parseExactInteger(rawVncnodeId);
        if (nodeId == null || nodeId <= 0 || (vncnodeId != null && vncnodeId <= 0)) {
            return ResponseResult.fail(ResponseResult.RespCode.DATA_ERROR.getCode(), "节点和 VNC 控制器 ID 必须为正整数");
        }
        if (rawVncnodeId != null && vncnodeId == null) {
            return ResponseResult.fail(ResponseResult.RespCode.DATA_ERROR.getCode(), "节点或 VNC 控制器 ID 格式无效");
        }
        Master node = masterService.getById(nodeId);
        if (node == null) {
            return ResponseResult.fail(ResponseResult.RespCode.DATA_ERROR.getCode(), "节点不存在");
        }
        if (vncnodeId != null) {
            Vncnode controller = vncnodeService.getById(vncnodeId);
            if (controller == null || !Integer.valueOf(0).equals(controller.getStatus())) {
                return ResponseResult.fail(ResponseResult.RespCode.DATA_ERROR.getCode(), "VNC 控制器不存在或未启用");
            }
        }
        if (java.util.Objects.equals(node.getPreferredVncnodeId(), vncnodeId)) {
            return ResponseResult.ok("节点 VNC 控制器配置未变化");
        }
        return masterService.updatePreferredVncnodeId(nodeId, vncnodeId)
                ? ResponseResult.ok(vncnodeId == null ? "已清除节点优先 VNC 控制器" : "节点优先 VNC 控制器设置成功")
                : ResponseResult.fail("节点 VNC 控制器配置失败");
    }

    private Integer parseExactInteger(Object rawValue) {
        if (rawValue == null) {
            return null;
        }
        String value = String.valueOf(rawValue);
        if (!value.matches("-?(0|[1-9][0-9]*)")) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 获取指定虚拟机的vnc地址
    * @DateTime: 2023/11/24 23:01
    */
    @AdminApiCheck
    @GetMapping(value = "/{node}/getVnc")
    public ResponseResult<Object> getVnc(@PathVariable(name = "node") String node,
                                         @RequestParam(name = "hostId") Long hostId,
                                         @RequestParam(name = "page",defaultValue = "1") Integer page,
                                         @RequestParam(name = "size",defaultValue = "5") Integer size) throws UnauthorizedException {
        if (node.equals("pve")){
            UnifiedResultDto<Object> resultDto = vncService.getVncInfo(hostId, page, size);
            if (resultDto.getResultCode().getCode() != UnifiedResultCode.SUCCESS.getCode()) {
                return ResponseResult.fail(resultDto.getResultCode().getCode(),resultDto.getResultCode().getMessage());
            }
            return ResponseResult.ok(resultDto.getData());
        }
        else {
            return ResponseResult.fail("暂不支持该节点");
        }
    }

    /**
    * @Author: mryunqi
    * @Description: 修改指定虚拟机的VNC密码
    * @DateTime: 2023/11/26 15:17
    */
    @AdminApiCheck
    @RequestMapping(value = "/{node}/updateVncPassword",method = {RequestMethod.POST,RequestMethod.PUT})
    public ResponseResult<Object> updateVncPassword(@PathVariable(name = "node") String node,
                                                    @RequestBody Vncinfo vncinfo) throws UnauthorizedException {
        if (node.equals("pve")){
            // 判断hostId是否为空
            if (vncinfo.getHostId() == null){
                return ResponseResult.fail("hostId不能为空");
            }
            // 判断vncPassword是否为空
            if (vncinfo.getPassword() == null){
                return ResponseResult.fail("Password不能为空");
            }
            // 获取虚拟机信息
            Vmhost vmhost = vmhostService.getById(vncinfo.getHostId());
            // 如果虚拟机不存在
//            if (vmhost == null){
//                // 将vmHostId作为为vmid
//                vmhost = vmhostService.getVmhostByVmId(Math.toIntExact(vncinfo.getHostId()));
//            }
            // 如果虚拟机还是不存在
            if (vmhost == null){
                return ResponseResult.fail("虚拟机不存在");
            }
            Vncinfo currentVncinfo = vncinfoService.selectVncinfoByHostId(Long.valueOf(vmhost.getId()));
            // 如果虚拟机没有vnc信息
            if (currentVncinfo == null){
                return ResponseResult.fail("虚拟机没有VNC信息,请先获取VNC信息");
            }
            currentVncinfo.setPassword(vncinfo.getPassword());
            // 修改vnc密码
            if (vncinfoService.updateVncinfo(currentVncinfo)){
                return ResponseResult.ok("修改成功");
            }
            else {
                return ResponseResult.fail("修改失败");
            }
        }
        else {
            return ResponseResult.fail("暂不支持该节点");
        }
    }

}
