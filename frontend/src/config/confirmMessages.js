/**
 * 管理端危险操作二次确认文案（集中维护）。
 * 每个函数返回确认弹窗正文；必须写清操作后果，页面不要自行拼写危险提示。
 */
export const DANGER_CONFIRM = Object.freeze({
  deleteDevice: (name) =>
    `确认删除设备「${name}」？删除后设备档案不可恢复，相关保修提醒会一并移除；若设备还有未完成巡检单，将无法删除。`,
  disableDevice: (name) =>
    `确认停用设备「${name}」？停用后该设备不再参与巡检任务；如需恢复请重新启用。`,
  scrapDevice: (name) =>
    `确认报废设备「${name}」？报废后设备不可恢复，也不能继续安排巡检。`,
  deleteKey: (id) =>
    `确认删除钥匙记录 #${id}？删除后记录不可恢复；借出中的钥匙需先归还才能删除。`,
  deleteInspectionPlan: (name) =>
    `确认删除巡检计划「${name}」？删除后计划不可恢复，该计划下未完成的任务会被取消。`,
  pauseInspectionPlan: (name) =>
    `确认暂停巡检计划「${name}」？暂停后不再自动生成新任务，可随时重新启用。`,
  rejectOrder: (id) =>
    `确认驳回工单 #${id}？驳回后工单将关闭，住户会收到驳回原因并需重新提交才能再次处理。`,
  batchRejectOrders: (count) =>
    `确认批量驳回所选 ${count} 条工单？驳回后这些工单将关闭，住户会收到驳回原因并需重新提交。`,
  rejectPayment: (amount) =>
    `确认驳回这笔 ${amount} 的缴费？驳回后该笔缴费不会入账，住户会看到驳回原因并需重新缴费。`,
  rejectVisitor: (name) =>
    `拒绝访客「${name}」的预约？拒绝后预约失效，访客无法凭预约码到访；如需来访请让住户重新预约。`,
  disableUser: (name) =>
    `确认禁用「${name}」的账号？禁用后该账号将无法登录，已登录会话在有效期结束后失效；如需恢复请重新启用。`,
  enableUser: (name) =>
    `确认启用「${name}」的账号？启用后该账号可以重新登录并恢复使用。`,
  cancelInvoice: (id, title) =>
    `确认作废发票 #${id}（${title}）？作废后发票不可恢复，该笔缴费可以重新申请开票。`,
  deleteProject: (name) =>
    `确认删除小区「${name}」？删除后小区不再显示且不可恢复；若仍有楼栋或房屋，需先处理后再删除。`,
  deleteBuilding: (name) =>
    `确认删除楼栋「${name}」？删除后不可恢复；楼栋下仍有房间时无法删除。`,
  deleteUnit: (name) =>
    `确认删除单元「${name}」？删除后不可恢复；单元下仍有房间时无法删除。`,
  deleteRoom: (roomNo) =>
    `确认删除房间「${roomNo}」？删除后不可恢复；已绑定业主/住户或存在未结清账单时无法删除。`,
  deleteLease: (id) =>
    `确认删除合同 #${id}？删除后合同记录不可恢复；生效中的合同需先终止。`,
  terminateLease: (id) =>
    `确认终止合同 #${id}？终止后合同不可恢复，房屋将释放为空置。`,
  deleteRenovation: (id) =>
    `确认删除装修备案 #${id}？删除后备案及巡查记录不可恢复；仅备案中的记录可删除。`,
  rejectRenovation: (id) =>
    `确认驳回装修备案 #${id}？驳回后本次备案终止，房屋不会进入装修状态；如需装修需重新提交备案。`,
  deleteNoticeDraft: (title) =>
    `确认删除公告草稿「${title}」？删除后不可恢复，也不能再编辑。`,
  revokeNotice: (title) =>
    `确认撤回公告「${title}」？撤回后住户端立即不可见，公告保留为「已撤回」。`,
  unbindResident: (name) =>
    `确认解绑「${name}」与房屋的关系？解绑后对方将无法通过该房屋提交报修、查看账单和访客预约。`
})
