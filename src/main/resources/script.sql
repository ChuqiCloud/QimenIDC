create table vm_id_allocation_lock
(
    id int primary key
) engine=InnoDB;

insert into vm_id_allocation_lock (id) values (1);

create table vm_id_reservation
(
    node_id int not null,
    vmid int not null,
    owner varchar(100) not null,
    host_id int null,
    source_node_id int null,
    create_time bigint not null,
    primary key (node_id, vmid),
    unique index uk_vm_id_reservation_owner (owner),
    unique index uk_vm_id_reservation_host (host_id)
) engine=InnoDB;

create table area
(
    id     int auto_increment
        primary key,
    name   varchar(255)  not null,
    geo    varchar(255)  null comment '地理信息',
    parent int           null comment '父级',
    realm  int default 0 not null
);

create table config
(
    id                     int                         not null
        primary key,
    token                  varchar(255) default '0'    not null,
    linux_system_disk_size int          default 40     null,
    win_system_disk_size   int          default 60     null,
    bwlimit                bigint       default 512000 null comment '默认io限制',
    vnc_time               int          default 120    null comment 'vnc失效时间，单位分钟',
    version                varchar(255)                null,
    build                  varchar(255)                null,
    installed              int          default 1      not null comment '0=否;1=是',
    delete_days           int  default 3     null comment '回收站删除天数'
);

create table configuretemplate
(
    id               int auto_increment
        primary key,
    name             varchar(255)                null,
    cores            int                         null comment '核数',
    sockets          int                         null,
    threads          int                         null,
    devirtualization int                         null,
    kvm              int                         null,
    cpu_model        int                         null,
    model_group      int                         null,
    nested           int                         null,
    cpu              varchar(255)                null,
    cpu_units        int                         null,
    bwlimit          bigint                      null,
    arch             varchar(255)                null,
    acpi             int          default 1      null,
    memory           int          default 512    null,
    storage          varchar(255) default 'auto' null,
    vga              varchar(20)                 null comment '显示设备类型(std/qxl/virtio等)，决定VNC控制台默认分辨率',
    system_disk_size int                         null,
    data_disk        json                        null,
    bandwidth        int                         null,
    on_boot          int          default 0      null
)
    comment '配置模板';

create table cpuinfo
(
    id          int auto_increment
        primary key,
    cpu         varchar(255) null,
    name        varchar(255) null,
    family      int          null,
    model       int          null,
    stepping    int          null,
    level       varchar(255) null,
    xlevel      varchar(255) null comment 'cpu拓展型号',
    vendor      varchar(255) null comment '厂商',
    l3_cache    int          null comment '三缓',
    other       text         null,
    create_date varchar(13)  null
);

create table flowdata
(
    id          int auto_increment
        primary key,
    node_id     int              null,
    hostid      int              null,
    rrd         json             null,
    used_flow   double default 0 not null comment '已用流量',
    in_flow     double default 0 not null comment '入站流量（对应PVE netin）',
    out_flow    double default 0 not null comment '出站流量（对应PVE netout）',
    status      int    default 0 not null comment '0=未同步;1=已同步',
    create_date varchar(20)      null,
    index idx_flowdata_host_status_create_date (hostid, status, create_date)
);

create table ippool
(
    id          int auto_increment
        primary key,
    node_id     int           not null,
    vm_id       int           null,
    pool_id     int           null,
    ip          varchar(64)   not null,
    ip_version  int default 4 not null comment 'IP版本 4/6',
    subnet_mask varchar(64)   not null,
    gateway     varchar(64)   not null,
    mac         varchar(255)  null,
    dns1        varchar(64)   null,
    dns2        varchar(64)   null,
    status      int default 0 not null,
    unique index uk_ippool_node_version_ip (node_id, ip_version, ip)
);

create table ipstatus
(
    id        int auto_increment
        primary key,
    name      varchar(255) not null,
    gateway   varchar(64)  null,
    ip_version int default 4 not null comment 'IP版本 4/6',
    mask      int          null,
    dns1      varchar(64)  null,
    dns2      varchar(64)  null,
    available int          null comment '可用',
    used      int          null comment '已用',
    disable   int          null comment '禁用',
    nodeId    int          null
);
create table ipforward
(
    id          int auto_increment
        primary key,
    node_id     int           not null,
    vm_id       int           null,
    port          varchar(15)   not null,
    vm_ip varchar(15)   not null,
    vm_port     varchar(15)   not null,
    status      int default 0 not null
);
create table master
(
    id                int auto_increment
        primary key,
    name              varchar(255)               null,
    area              int                        null,
    host              varchar(255)               not null,
    port              int          default 8006  not null,
    username          varchar(255)               not null,
    password          text                       not null,
    ssh_password      text                       null comment '加密存储的节点SSH凭据，仅供服务内部使用',
    realm             varchar(50)  default 'pam' not null,
    status            int          default 0     not null comment '0正常1停止',
    csrf_token        text                       null,
    ticket            text                       null,
    node_name         varchar(255) default 'pve' not null,
    auto_storage      varchar(255)               null,
    backup_storage    varchar(255)               null,
    controller_status int                        null,
    controller_port   int          default 7600  null comment '被控端口',
    qagent_version    varchar(64)                null comment '最近一次成功获取的QAgent程序版本',
    naton             int          default 0     not null comment '0关闭 1开启',
    natbridge             varchar(50)  null,
    natippool            int          default 0     not null comment 'nat ip池id',
    nataddr             varchar(50)  null comment 'nat展示地址',
    node_public_key     text         null comment '节点公钥(PEM证书)，用于核对节点证书与有效期',
    public_ip_mode      varchar(20)  default 'legacy' not null comment 'VPC公网接入模式 legacy/routed/l2_alias/proxy_arp',
    public_ip_interface varchar(64)  null comment 'VPC公网接入物理网卡',
    preferred_vncnode_id int          null comment '该PVE节点优先使用的VNC控制器ID'
);

create table modelgroup
(
    id           int auto_increment
        primary key,
    cpu_model    int          null,
    smbios_model varchar(255) null,
    args         text         null,
    info         text         null,
    create_date  varchar(13)  null
);

create table natcontroller
(
    id         int auto_increment
        primary key,
    name       varchar(255)  null,
    host       varchar(255)  null,
    port       int           null,
    port_range varchar(255)  null,
    status     int default 0 not null
);

create table nat_forward_rule
(
    id               int auto_increment primary key,
    rule_key         varchar(255) not null comment '规则唯一键',
    rule_type        varchar(20)  not null comment '规则类型 port/ip',
    node_id          int          not null comment '宿主机节点ID',
    host_id          int          not null comment '虚拟机主机ID',
    source_ip        varchar(64)  not null,
    source_port      int          null,
    destination_ip   varchar(64)  not null,
    destination_port int          null,
    protocol         varchar(10)  null,
    create_time      bigint       null,
    update_time      bigint       null,
    unique index uk_nat_forward_rule_key (rule_key),
    index idx_nat_forward_rule_host (host_id, rule_type),
    index idx_nat_forward_rule_node (node_id, rule_type)
) comment '主控NAT转发规则';

create table nat_sync_state
(
    id               int auto_increment primary key,
    node_id          int           not null comment '宿主机节点ID',
    initial_imported int default 0 not null comment '是否完成首次导入 0否 1是',
    in_sync          int default 0 not null comment '是否同步正常 0否 1是',
    last_message     varchar(255)  null,
    last_import_time bigint        null,
    last_sync_time   bigint        null,
    unique index uk_nat_sync_state_node (node_id)
) comment 'NAT规则同步状态';

create table os
(
    id          int auto_increment
        primary key,
    name        varchar(255)  not null,
    file_name   varchar(255)  null comment '文件全名',
    type        varchar(255)  null comment '镜像类型',
    arch        varchar(255)  null comment '镜像架构',
    os_type     varchar(255)  null comment '镜像操作系统名',
    node_status json          null,
    down_type   int default 0 not null comment '0=url下载;1=手动上传',
    url         varchar(255)  null,
    size        mediumtext    null,
    path        varchar(255)  null,
    cloud       int default 0 null comment 'cloud-init(0=未开启 1=开启)',
    status      int           null,
    reason      text          null comment '异常原因',
    create_time mediumtext    null
);

create table smbios
(
    id          int auto_increment
        primary key,
    type        int         null,
    model       json        null,
    info        text        null,
    create_date varchar(13) null
);

create table subnet
(
    id        int auto_increment
        primary key,
    nodeid    int                           null,
    subnet    varchar(255)                  null,
    type      varchar(255) default 'subnet' not null,
    vnet      varchar(255)                  not null,
    gateway   varchar(255)                  null,
    mask      int                           null,
    dns       varchar(255)                  null,
    snat      int          default 0        not null,
    available int                           null,
    used      int                           null,
    disable   int                           null,
    state     varchar(255) default 'new'    not null
);

create table subnetpool
(
    id        int auto_increment
        primary key,
    node_id   int           null,
    vm_id     int           null,
    subnat_id int           null,
    ip        varchar(255)  null,
    mask      int           null,
    gateway   varchar(15)   null,
    mac       varchar(255)  null,
    dns       varchar(15)   null,
    status    int default 0 not null,
    unique index uk_subnetpool_node_subnet_ip (node_id, subnat_id, ip)
);

create table sysapi
(
    id          int auto_increment
        primary key,
    appid       varchar(255) not null,
    appkey      varchar(255) not null,
    info        varchar(255) null comment '备注',
    status      int          null comment '0=正常，1=停用',
    create_date mediumtext   null
);

create table sysuser
(
    id        int auto_increment
        primary key,
    uuid      varchar(255) not null,
    username  varchar(255) not null,
    password  varchar(255) not null,
    name      varchar(255) null,
    phone     varchar(20)  null,
    email     varchar(255) null,
    logindate varchar(255) null,
    mfa_type varchar(16) default 'none' not null comment '二步验证方式 none/totp/passkey',
    totp_secret text null comment '加密存储的TOTP密钥(新密钥Base32，兼容历史Base64URL)',
    totp_confirmed_time bigint null comment 'TOTP绑定确认时间戳(毫秒)',
    totp_last_step bigint null comment '最近一次已消费的TOTP时间片',
    passkey_enabled int default 0 not null comment '是否已绑定Passkey 0否 1是'
);

create table if not exists sys_passkey
(
    id                bigint auto_increment primary key,
    userid            int           not null comment '管理员ID',
    credential_id     varchar(512)  not null comment 'base64url编码的凭据ID',
    public_key        text          not null comment 'base64url编码的COSE公钥',
    sign_count        bigint        default 0 not null comment '签名计数器',
    backup_eligible   int           default 0 not null comment '是否支持备份 0否 1是',
    backup_state      int           default 0 not null comment '是否已备份 0否 1是',
    algorithm         int           not null comment '认证器算法 -7 ES256 / -257 RS256',
    device_name       varchar(100)  null comment '设备展示名称',
    aaguid            varchar(64)   null comment 'base64url编码的AAGUID',
    create_time       bigint        not null comment '创建时间戳(毫秒)',
    last_used_time    bigint        null comment '最近使用时间戳(毫秒)',
    unique index uk_sys_passkey_credential (credential_id),
    index idx_sys_passkey_userid (userid)
) comment '管理员Passkey凭据';

create table if not exists sys_passkey_challenge
(
    challenge  varchar(64) character set ascii collate ascii_bin primary key,
    type       varchar(24) not null,
    user_uuid  varchar(64) null,
    expires_at bigint not null,
    index idx_passkey_challenge_expiry (expires_at)
);

create table if not exists login_attempt_guard
(
    guard_key      varchar(512) primary key,
    guard_type     varchar(16)  not null comment 'IP 或 ACCOUNT_IP',
    username_key   varchar(255) null,
    client_ip      varchar(128) not null,
    failure_count  int          not null default 0,
    window_started bigint       not null,
    locked_until   bigint       not null default 0,
    update_time    bigint       not null,
    index idx_login_guard_locked_until (locked_until),
    index idx_login_guard_ip (client_ip)
) engine=InnoDB comment '登录失败计数与锁定';

create table if not exists rescue_vm_state
(
    id               bigint auto_increment primary key,
    host_id          int          not null,
    node_id          int          not null,
    vmid             int          not null,
    image_id         varchar(64)  not null,
    image_url        varchar(512) not null,
    file_name        varchar(255) not null,
    storage          varchar(64)  null,
    original_ide2    text         null,
    original_boot    varchar(255) null,
    original_running int          null,
    iso_volume       varchar(512) null,
    status           varchar(20)  not null,
    error            varchar(1024) null,
    create_time      bigint       not null,
    update_time      bigint       not null,
    unique index uk_rescue_vm_state_host (host_id),
    index idx_rescue_vm_state_status (status)
) engine=InnoDB comment '虚拟机救援系统状态';

create table task
(
    id          int auto_increment
        primary key,
    nodeid      int         null,
    vmid        int         null,
    hostid      int         null,
    type        int         null,
    status      int         null,
    params      json        null,
    error       text        null,
    create_date varchar(13) null
);

create table vmhost
(
    id                    int auto_increment
        primary key,
    nodeid                int                                        not null,
    vmid                  int                                        null,
    hostname              varchar(255)                               not null,
    configure_template_id int                                        null,
    sockets               int                                        null,
    cores                 int                                        not null,
    threads               int                                        null,
    devirtualization      int                                        null,
    kvm                   int                                        null,
    cpu_model             int                                        null,
    model_group           int                                        null,
    cpu                   varchar(255)                               null,
    cpu_units             int                                        null,
    bwlimit               bigint                                     null,
    flow_limit            bigint       default 0                     not null comment '月流量上限',
    used_flow             double       default 0                     not null comment '已用流量',
    used_in_flow          double       default 0                     not null comment '当月入站/下行流量（单位字节）',
    used_out_flow         double       default 0                     not null comment '当月出站/上行流量（单位字节）',
    flow_type             varchar(10)  default 'in+out'              not null comment '流量计费类型 in/out/in+out',
    last_reset_flow       bigint       default 0                     not null comment '上次重置流量月份',
    args                  text                                       null,
    arch                  varchar(20)                                null,
    acpi                  int                                        null,
    memory                int                                        not null,
    swap                  int                                        null,
    agent                 int          default 1                     not null,
    username              varchar(255)                               null,
    password              text                                       null,
    ide0                  varchar(255)                               null,
    ide2                  varchar(255) default 'local-lvm:cloudinit' null comment 'cloud-init',
    net0                  varchar(255) default 'virtio,bridge=vmbr0' null,
    net1                  varchar(255)                               null,
    os                    varchar(255)                               null,
    os_name               varchar(255)                               null,
    os_type               varchar(20)                                null,
    iso                   varchar(255)                               null,
    template              varchar(255)                               null,
    on_boot               int                                        null,
    bandwidth             int                                        null,
    storage               varchar(255)                               null,
    system_disk_size      int                                        null,
    mbps_rd               int          default 0                     not null comment '读取长效限制 单位mb/s',
    mbps_rd_max           int          default 0                     not null comment '读取突发限制 单位mb/s',
    mbps_wr               int          default 0                     not null comment '写长效限制 单位mb/s',
    mbps_wr_max           int          default 0                     not null comment '写突发限制 单位mb/s',
    iops_rd               int          default 0                     not null comment 'iops读长效限制 单位ops/s',
    iops_rd_max           int          default 0                     not null comment 'iops读突发限制 单位ops/s',
    iops_wr               int          default 0                     not null comment 'iops写长效限制 单位ops/s',
    iops_wr_max           int          default 0                     not null comment 'iops写突发限制 单位ops/s',
    data_disk             json                                       null,
    bridge                varchar(255)                               null,
    network_type          varchar(20)  default 'classic'             not null comment '网络类型 classic/vpc',
    vpc_subnet_id         int                                        null comment 'VPC子网ID',
    ip_config             json                                       null,
    ip_data               text                                       null,
    nested                int          default 0                     not null comment '嵌套虚拟化',
    task                  json                                       null comment '任务流',
    status                int          default 0                     not null,
    pause_info            text                                       null comment '暂停原因',
    create_time           mediumtext                                 not null comment '创建时间',
    expiration_time       mediumtext                                 not null comment '到期时间',
    ip_list               text                                       null,
    ifnat                 int          default 0                     not null comment '是否nat 0否 1是',
    natnum                int          default 0                     not null comment 'nat端口转发数量',
    extra_flow_limit      bigint       default 0                     not null comment '临时流量包',
    reset_flow_time       int       default 0                     not null comment '流量重置日 0开通日 1月初',
    out_flow              int       default 0                     not null comment '超流操作0挂起 大于0表示限速x 单位kb',
    delete_state           int      default 0   comment '删除状态 0正常 1回收站 2已删除',
    last_disk_reconcile_time bigint default 0 not null comment '上次校正虚拟机磁盘显示容量时间戳（毫秒）',
    index idx_vmhost_status_nodeid (status, nodeid),
    index idx_vmhost_reset_flow_time (reset_flow_time),
    index idx_vmhost_disk_reconcile (delete_state, last_disk_reconcile_time)
);

create table vpc_ip_binding
(
    id             int auto_increment
        primary key,
    host_id        int         not null comment '虚拟机主机ID',
    vm_id          int         null comment 'Proxmox VMID',
    node_id        int         not null comment '节点ID',
    vpc_subnet_id  int         null comment 'VPC子网ID',
    ippool_id      int         null comment '公网IP池明细ID',
    subnetpool_id  int         null comment '私网IP池明细ID',
    public_ip      varchar(64) not null comment '公网IP',
    private_ip     varchar(64) not null comment '私网IP',
    forward_mode   varchar(20) default 'nat_1to1' not null comment '转发模式',
    delivery_mode  varchar(20) default 'legacy' not null comment '公网接入模式',
    interface_name varchar(64) null comment '公网接入物理网卡',
    address_installed int default 0 not null comment '是否由QAgent添加了公网地址',
    route_installed int default 0 not null comment '是否由QAgent添加了公网路由',
    last_check_time bigint null,
    last_error varchar(1024) null,
    status         int         default 1          not null comment '状态 0已删除 1有效',
    create_time    bigint      null,
    update_time    bigint      null,
    index idx_vpc_ip_binding_host_status (host_id, status),
    index idx_vpc_ip_binding_public_ip (public_ip),
    index idx_vpc_ip_binding_private_ip (private_ip)
) comment 'VPC公网IP与私网IP绑定关系';

create table security_group
(
    id                     int auto_increment
        primary key,
    host_id                int                      null comment '虚拟机主机ID',
    name                   varchar(100)             not null comment '安全组名称',
    description            varchar(255)             null comment '描述',
    default_ingress_action varchar(20) default 'drop' not null comment '默认入站动作 accept/drop',
    default_egress_action  varchar(20) default 'accept' not null comment '默认出站动作 accept/drop',
    is_template            int         default 0    not null comment '是否模板 0否 1是',
    is_default             int         default 0    not null comment '是否默认安全组 0否 1是',
    status                 int         default 1    not null comment '状态 0已删除 1有效',
    create_time            bigint                   null,
    update_time            bigint                   null,
    index idx_security_group_host_status (host_id, status),
    index idx_security_group_status (status),
    index idx_security_group_template_default (is_template, is_default)
) comment '安全组';

create table security_group_rule
(
    id              int auto_increment
        primary key,
    group_id        int                         not null comment '安全组ID',
    direction       varchar(20) default 'ingress' not null comment '方向 ingress/egress',
    protocol        varchar(20) default 'all'   not null comment '协议 tcp/udp/icmp/all',
    port_start      int                         null comment '起始端口或ICMP类型',
    port_end        int                         null comment '结束端口',
    remote_cidr     varchar(64) default '0.0.0.0/0' not null comment '远端CIDR',
    remote_group_id int                         null comment '引用安全组ID',
    action          varchar(20) default 'accept' not null comment '动作 accept/drop',
    priority        int         default 100     not null comment '优先级，数字越小越优先',
    remark          varchar(255)                null comment '备注',
    status          int         default 1       not null comment '状态 0已删除 1有效',
    create_time     bigint                      null,
    update_time     bigint                      null,
    index idx_security_group_rule_group (group_id, status, priority),
    index idx_security_group_rule_remote_group (remote_group_id)
) comment '安全组规则';

create table security_group_binding
(
    id           int auto_increment
        primary key,
    group_id     int                         not null comment '安全组ID',
    host_id      int                         not null comment '虚拟机主机ID',
    vm_id        int                         null comment 'Proxmox VMID',
    node_id      int                         not null comment '节点ID',
    network_type varchar(20) default 'classic' not null comment '网络类型 classic/vpc',
    status       int         default 1       not null comment '状态 0已删除 1有效',
    create_time  bigint                      null,
    update_time  bigint                      null,
    index idx_security_group_binding_host (host_id, status),
    index idx_security_group_binding_group (group_id, status)
) comment '安全组绑定';

create table security_group_sync
(
    id             int auto_increment
        primary key,
    host_id        int          not null comment '虚拟机主机ID',
    vm_id          int          null comment 'Proxmox VMID',
    node_id        int          not null comment '节点ID',
    rule_hash      varchar(128) null comment '规则哈希',
    in_sync        int default 0 not null comment '是否一致 0否 1是',
    last_message   varchar(255) null comment '最后同步消息',
    last_sync_time bigint       null comment '最后同步时间',
    index idx_security_group_sync_host (host_id),
    index idx_security_group_sync_node (node_id)
) comment '安全组同步状态';

create table vm_init_script
(
    id              int auto_increment
        primary key,
    name            varchar(100)             not null comment '初始化脚本名称',
    script_type     varchar(20) default 'shell' not null comment '脚本类型 auto/shell/bash/powershell/cmd',
    run_mode        varchar(20) default 'qemu_agent' not null comment '运行模式 qemu_agent',
    target_os       varchar(20) default 'auto' not null comment '目标系统 auto/linux/windows',
    content         mediumtext               not null comment '脚本内容',
    linux_content   mediumtext               null comment 'Linux脚本内容',
    windows_content mediumtext               null comment 'Windows脚本内容',
    timeout_seconds int         default 300   not null comment '执行超时时间秒',
    status          int         default 1     not null comment '状态 0删除 1启用 2停用',
    remark          varchar(255)             null comment '备注',
    create_time     bigint                   null,
    update_time     bigint                   null,
    index idx_vm_init_script_status (status)
) comment '虚拟机初始化脚本模板';

create table vm_init_script_record
(
    id           int auto_increment
        primary key,
    script_id    int          not null comment '初始化脚本ID',
    host_id      int          not null comment '虚拟机主机ID',
    vmid         int          null comment 'Proxmox VMID',
    node_id      int          not null comment '节点ID',
    trigger_type varchar(20)  not null comment '触发类型 create/reinstall/manual',
    status       varchar(20)  default 'pending' not null comment '执行状态 pending/running/success/failed',
    pid          int          null comment 'QEMU Guest Agent进程ID',
    exit_code    int          null comment '退出码',
    stdout       mediumtext   null comment '标准输出',
    stderr       mediumtext   null comment '标准错误',
    error        text         null comment '错误信息',
    run_count    int          default 0 not null comment '执行次数',
    create_time  bigint       null,
    update_time  bigint       null,
    start_time   bigint       null,
    finish_time  bigint       null,
    index idx_vm_init_script_record_host (host_id, status),
    index idx_vm_init_script_record_script (script_id),
    index idx_vm_init_script_record_node (node_id)
) comment '虚拟机初始化脚本执行记录';

create table vm_resource_rank
(
    id             int auto_increment
        primary key,
    rank_type      varchar(20)  not null comment 'cpu or memory',
    rank_no        int          not null comment 'rank number',
    host_id        int          null,
    vmid           int          null,
    hostname       varchar(255) null,
    node_id        int          null,
    node_name      varchar(255) null,
    cpu            double       default 0 not null,
    cpu_percent    double       default 0 not null,
    memory         bigint       default 0 not null,
    memory_mb      double       default 0 not null,
    max_memory     bigint       default 0 not null,
    max_memory_mb  double       default 0 not null,
    memory_percent double       default 0 not null,
    collect_time   bigint       not null,
    index vm_resource_rank_type_no_index (rank_type, rank_no)
);

create table vncdata
(
    id              int auto_increment
        primary key,
    vnc_id          bigint        null,
    host_id         int           null,
    node_id         int           null,
    port            int           null,
    status          int default 0 not null comment '0=正常；1=失效',
    create_date     bigint        null,
    expiration_time bigint        null comment '失效时间'
);

create table vncinfo
(
    id       int auto_increment
        primary key,
    host_id  bigint       null,
    vmid     bigint       null,
    host     varchar(255) null comment '控制器连接地址',
    port     int          null comment 'vnc端口',
    username varchar(255) null,
    password text         null comment '加密的虚拟机凭据'
);

create table vncnode
(
    id          int auto_increment
        primary key,
    name        varchar(255)     not null comment '别称',
    host        varchar(255)     null,
    proxy_source_ips text        null comment 'VNC代理访问被控端的源IP/CIDR列表，空值回退host解析',
    port        int default 7600 not null comment '控制器端口',
    domain      varchar(255)     null,
    protocol    int default 0    not null comment '0=false;1=true',
    proxy       int default 0    not null comment '0=false;1=true',
    status      int default 0    not null comment '0=true；1=false',
    create_date bigint           null comment '创建日期'
);

create table vnets
(
    id    int auto_increment
        primary key,
    vnet  varchar(255)                null,
    zone  varchar(255)                null,
    alias varchar(255)                null,
    tag   int                         null,
    type  varchar(255) default 'vnet' not null,
    state varchar(255) default 'new'  not null
);

create table zones
(
    id         int auto_increment
        primary key,
    node_id    int                        null,
    type       varchar(255)               null,
    zone       varchar(255)               null,
    nodes      varchar(255)               null,
    ipam       varchar(255)               null,
    dns        varchar(255)               null,
    reversedns varchar(255)               null,
    state      varchar(255) default 'new' not null
);

create table agent_trust
(
    id            bigint auto_increment primary key,
    cluster_id    varchar(64)   not null comment '集群标识，同一套主控库共用',
    member_id     varchar(64)   default 'legacy' not null comment '主控实例标识',
    address       varchar(128)  not null comment '可信管理源地址(CIDR)',
    source        varchar(16)   not null comment '来源 local主控自报 probe节点实测',
    node_id       int           null comment '上报该地址的被控节点ID',
    create_time   bigint        not null comment '创建时间戳(毫秒)',
    last_seen     bigint        not null comment '最近一次上报时间戳(毫秒)',
    unique index uk_agent_trust_member (cluster_id, member_id, source, node_id, address),
    index idx_agent_trust_seen (last_seen)
);

create table system_log
(
    id               int auto_increment
        primary key,
    request_id       varchar(64)  null,
    log_type         varchar(32)  null,
    level            varchar(16)  null,
    method           varchar(16)  null,
    uri              varchar(255) null,
    host_id          int          null comment '虚拟机数据库ID',
    path_pattern     varchar(255) null,
    handler          varchar(255) null,
    client_ip        varchar(64)  null,
    operator         varchar(255) null,
    auth_type        varchar(32)  null,
    query_string     text         null,
    request_body     text         null,
    http_status      int          null,
    business_code    int          null,
    business_message text         null,
    response_body    text         null,
    duration_ms      bigint       null,
    exception        text         null,
    content          text         null,
    create_time      bigint       null,
    index idx_system_log_create_time (create_time),
    index idx_system_log_type_create_time (log_type, create_time),
    index idx_system_log_request_id (request_id),
    index idx_system_log_level (level),
    index idx_system_log_host_id_create_time (host_id, create_time)
);


