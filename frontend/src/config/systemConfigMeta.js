/** 配置中心：按配置键补充一句话用途与内置默认值（只用于展示/确认，不改变读写逻辑）。 */
export const SYSTEM_CONFIG_GROUP_ORDER = [
  '登录与安全',
  '支付',
  '访客管理',
  '上传与附件',
  '租赁合同',
  '钥匙管理',
  '工单',
  '通知',
  '安全与密钥',
  '通用'
]

export const SYSTEM_CONFIG_META = Object.freeze({
  'security.login.max-failures': {
    description: '连续登录失败达到该次数后锁定账号，防止暴力尝试。',
    defaultValue: '5'
  },
  'security.login.lock-minutes': {
    description: '账号被锁定后自动解锁的等待时长（分钟）。',
    defaultValue: '10'
  },
  'security.datascope.admin-filtered': {
    description: '是否要求超管也按所属小区过滤数据；关闭时超管可查看全部小区。',
    defaultValue: 'false'
  },
  'payment.expire-hours': {
    description: '待确认支付流水超过该小时数后自动取消。',
    defaultValue: '48'
  },
  'visitor.expire-hours': {
    description: '访客预约过期后的宽限时间（小时）。',
    defaultValue: '2'
  },
  'visitor.slot-minutes': {
    description: '同一手机号或房屋在该时间窗内重复预约会被判定为重复（分钟）。',
    defaultValue: '60'
  },
  'upload.max-size-bytes': {
    description: '单张图片允许上传的最大字节数（默认 2MB）。',
    defaultValue: '2097152'
  },
  'attachment.orphan-hours': {
    description: '无引用物理文件保留多少小时后自动清理。',
    defaultValue: '24'
  },
  'attachment.purge-days': {
    description: '已软删附件记录保留多少天后彻底清理物理文件。',
    defaultValue: '7'
  },
  'lease.expiry-remind-days': {
    description: '租赁合同到期前提前多少天提醒。',
    defaultValue: '30'
  },
  'key.borrow-default-days': {
    description: '钥匙借出时未指定归还日期，默认借用多少天。',
    defaultValue: '3'
  },
  'order.list-max-scan': {
    description: '住户工单列表最多扫描条数，防止结果集过大。',
    defaultValue: '1000'
  },
  'notification.title-max-length': {
    description: '站内通知标题允许的最大长度，超出会截断。',
    defaultValue: '100'
  },
  'notification.content-max-length': {
    description: '站内通知内容允许的最大长度，超出会截断。',
    defaultValue: '500'
  },
  'demo.secret': {
    description: '演示用敏感配置，数据库保存 AES-GCM 密文，列表仅回显掩码。',
    defaultValue: '加密保存'
  }
})

export function systemConfigMeta(key) {
  return SYSTEM_CONFIG_META[key] || { description: '', defaultValue: '—' }
}

export function systemConfigGroupRank(group) {
  const index = SYSTEM_CONFIG_GROUP_ORDER.indexOf(group)
  return index === -1 ? SYSTEM_CONFIG_GROUP_ORDER.length : index
}
