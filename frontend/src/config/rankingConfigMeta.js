/** 排名配置分组与每项说明/默认值；仅五维可调权重支持在线修改，其余项只读展示。 */
const item = (key, label, description, defaultValue, extra = {}) => ({
  key,
  label,
  description,
  defaultValue,
  ...extra
})

export const RANKING_CONFIG_GROUPS = Object.freeze([
  {
    key: 'weights',
    title: '评分权重',
    icon: 'trophy',
    items: [
      item('weight.dim.rating', '评分质量', '评分质量在维修工信用评分中的权重，五个维度合计必须为 100%。', 0.3, { field: 'rating', editable: true, percent: true }),
      item('weight.dim.sample', '样本充分度', '样本充分度在维修工信用评分中的权重，五个维度合计必须为 100%。', 0.2, { field: 'sample', editable: true, percent: true }),
      item('weight.dim.completion', '完成率', '完成率在维修工信用评分中的权重，五个维度合计必须为 100%。', 0.2, { field: 'completion', editable: true, percent: true }),
      item('weight.dim.speed', '处理时效', '处理时效在维修工信用评分中的权重，五个维度合计必须为 100%。', 0.15, { field: 'speed', editable: true, percent: true }),
      item('weight.dim.reputation', '口碑', '口碑在维修工信用评分中的权重，五个维度合计必须为 100%。', 0.15, { field: 'reputation', editable: true, percent: true }),
      item('weight.rating', '评分维度权重', '贝叶斯评分中评分维度的权重，仅作当前生效值展示。', 0.6, { percent: true }),
      item('weight.sample', '样本量维度权重', '贝叶斯评分中样本量维度的权重，仅作当前生效值展示。', 0.4, { percent: true }),
      item('rank.weight.freshness', '榜单新鲜度权重', '榜单排序时新鲜度因素的权重，仅作当前生效值展示。', 0.4, { percent: true }),
      item('rank.weight.seller', '榜单卖家权重', '榜单排序时卖家信用因素的权重，仅作当前生效值展示。', 0.6, { percent: true }),
      item('buyer.new_weight', '新买家权重', '新买家成交在计分中的权重，用于抑制新号刷分。', 0.5, { percent: true }),
      item('sample.full', '样本量满分线', '评价数量达到该值后样本充分度拿满。', 20),
      item('prior.mean', '先验均分', '没有评价时的贝叶斯先验平均分。', 3.5),
      item('prior.count', '先验条数', '贝叶斯平滑中作为先验的等效评价条数。', 5),
      item('penalty.cancel_factor', '取消率扣分系数', '取消率换算为扣分时的系数。', 0.3),
      item('penalty.report', '单次举报扣分', '每条成立的举报扣除的信用分。', 5.0),
      item('decay.floor', '时间衰减下限', '时间衰减权重的最低值，避免历史差评被完全洗白。', 0.3),
      item('level.thresholds', '等级阈值', '银牌、金牌、铂金等级对应的信用分门槛。', '{"SILVER":3.80,"GOLD":4.30,"PLATINUM":4.60}'),
      item('rank.default_seller_score', '新卖家默认分', '没有足够评价时榜单使用的新卖家默认信用分。', 35)
    ]
  },
  {
    key: 'antiBrush',
    title: '防刷规则',
    icon: 'shield',
    items: [
      item('anti_brush.pair_limit', '同对买卖家计分上限', '同一对买卖家在同一周期内最多计入几笔计分交易。', 3),
      item('deal.cap', '成交量计分上限', '成交量最多计入多少笔，防止刷单无限加分。', 30),
      item('buyer.new_days', '新买家保护天数', '买家注册后多少天内视为新买家，适用新买家权重。', 7),
      item('security.login.max_failures', '登录失败上限', '同一账号连续登录失败多少次后触发锁定。', 5),
      item('rank.min_reviews', '入榜最少评价数', '维修工至少有多少条评价才进入榜单。', 3),
      item('rank.top_n', '榜单展示人数', '榜单最多展示的维修工人数。', 20)
    ]
  },
  {
    key: 'timeout',
    title: '超时设置',
    icon: 'clock',
    items: [
      item('speed.target_hours', '处理时效目标小时', '维修工接单到完工在该小时数内视为处理时效满分。', 72),
      item('window.days', '评分统计时间窗', '评分与排名统计向前回溯的天数。', 180),
      item('rank.fresh_days', '新鲜度天数', '榜单排序计算新鲜度时统计的最近天数。', 7),
      item('security.login.lock_minutes', '登录锁定时长', '账号因连续登录失败被锁定的分钟数。', 10)
    ]
  }
])

export const RANKING_CONFIG_ITEMS = Object.freeze(
  RANKING_CONFIG_GROUPS.flatMap((group) => group.items.map((entry) => ({ ...entry, groupKey: group.key })))
)
