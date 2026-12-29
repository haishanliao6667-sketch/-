-- =============================================================================
--  校园集市（Campus Market）—— 数据库结构
--  MySQL 8.0 / InnoDB / utf8mb4
--  说明：本脚本可重复执行（DROP IF EXISTS + CREATE），用于开发与演示环境初始化。
-- =============================================================================

CREATE DATABASE IF NOT EXISTS campus_market
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

USE campus_market;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- -----------------------------------------------------------------------------
-- 一、基础数据
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS t_campus;
CREATE TABLE t_campus (
  id            INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '校区ID',
  name          VARCHAR(64)  NOT NULL                COMMENT '校区名称',
  address       VARCHAR(128) DEFAULT NULL            COMMENT '地址',
  lng           DECIMAL(10,6) DEFAULT NULL           COMMENT '经度',
  lat           DECIMAL(10,6) DEFAULT NULL           COMMENT '纬度',
  sort_no       INT          NOT NULL DEFAULT 0      COMMENT '排序',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_campus_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='校区';

DROP TABLE IF EXISTS t_post_category;
CREATE TABLE t_post_category (
  id            INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  code          VARCHAR(32)  NOT NULL                COMMENT '分类编码',
  name          VARCHAR(32)  NOT NULL                COMMENT '分类名称',
  icon          VARCHAR(64)  DEFAULT NULL            COMMENT '图标',
  sort_no       INT          NOT NULL DEFAULT 0      COMMENT '排序',
  enabled       TINYINT      NOT NULL DEFAULT 1      COMMENT '是否启用 1是 0否',
  PRIMARY KEY (id),
  UNIQUE KEY uk_pcat_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态分类板块';

DROP TABLE IF EXISTS t_item_category;
CREATE TABLE t_item_category (
  id            INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '类目ID',
  parent_id     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '父类目，0为顶级',
  name          VARCHAR(32)  NOT NULL                COMMENT '类目名称',
  icon          VARCHAR(64)  DEFAULT NULL            COMMENT '图标',
  sort_no       INT          NOT NULL DEFAULT 0      COMMENT '排序',
  enabled       TINYINT      NOT NULL DEFAULT 1      COMMENT '是否启用',
  PRIMARY KEY (id),
  KEY idx_icat_parent (parent_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品类目';

DROP TABLE IF EXISTS t_topic;
CREATE TABLE t_topic (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '话题ID',
  name          VARCHAR(64)  NOT NULL                COMMENT '话题名（不含#）',
  description   VARCHAR(255) DEFAULT NULL            COMMENT '话题简介',
  post_count    INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '动态数',
  hot_score     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '热度分',
  status        TINYINT      NOT NULL DEFAULT 1      COMMENT '1正常 0隐藏',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_topic_name (name),
  KEY idx_topic_hot (status, hot_score DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='话题标签';

DROP TABLE IF EXISTS t_file;
CREATE TABLE t_file (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '文件ID',
  user_id       BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '上传者',
  path          VARCHAR(255) NOT NULL                COMMENT '对象存储路径',
  url           VARCHAR(255) NOT NULL                COMMENT '访问地址',
  thumb_url     VARCHAR(255) DEFAULT NULL            COMMENT '缩略图地址',
  size_byte     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '字节数',
  width         INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '宽',
  height        INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '高',
  mime          VARCHAR(64)  DEFAULT NULL            COMMENT 'MIME类型',
  ref_count     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '被引用次数，用于孤儿文件清理',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_file_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图片与文件';

-- -----------------------------------------------------------------------------
-- 二、用户与社交基础
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS t_user;
CREATE TABLE t_user (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  phone             VARCHAR(20)  DEFAULT NULL            COMMENT '手机号（登录账号）',
  email             VARCHAR(64)  DEFAULT NULL            COMMENT '校园邮箱',
  password_hash     VARCHAR(100) NOT NULL                COMMENT '密码哈希（BCrypt）',
  nickname          VARCHAR(32)  NOT NULL                COMMENT '昵称',
  avatar_url        VARCHAR(255) DEFAULT NULL            COMMENT '头像',
  signature         VARCHAR(128) DEFAULT NULL            COMMENT '个性签名',
  gender            TINYINT      NOT NULL DEFAULT 0      COMMENT '0保密 1男 2女',
  college           VARCHAR(64)  DEFAULT NULL            COMMENT '院系',
  major             VARCHAR(64)  DEFAULT NULL            COMMENT '专业',
  grade             VARCHAR(16)  DEFAULT NULL            COMMENT '年级',
  campus_id         INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '所在校区',
  building          VARCHAR(32)  DEFAULT NULL            COMMENT '楼栋（位置精度到楼栋）',
  student_no        VARCHAR(32)  DEFAULT NULL            COMMENT '学号',
  real_name         VARCHAR(32)  DEFAULT NULL            COMMENT '真实姓名（仅审核可见）',
  verify_status     TINYINT      NOT NULL DEFAULT 0      COMMENT '0未认证 1待审核 2已认证 3已驳回',
  verify_remark     VARCHAR(255) DEFAULT NULL            COMMENT '认证驳回原因',
  credit_score      INT          NOT NULL DEFAULT 60     COMMENT '信用分 0-100',
  deal_count        INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '成交次数',
  good_rate         DECIMAL(5,4) NOT NULL DEFAULT 0      COMMENT '好评率 0-1',
  fulfill_rate      DECIMAL(5,4) NOT NULL DEFAULT 0      COMMENT '履约率 0-1',
  violate_count     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '违规次数',
  report_valid_cnt  INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '被举报成立次数',
  post_visible      TINYINT      NOT NULL DEFAULT 0      COMMENT '动态可见 0全校 1仅好友',
  allow_search      TINYINT      NOT NULL DEFAULT 1      COMMENT '允许被搜索 1是 0否',
  allow_stranger_msg TINYINT     NOT NULL DEFAULT 0      COMMENT '允许陌生人私信',
  push_enabled      TINYINT      NOT NULL DEFAULT 1      COMMENT '推送开关',
  status            TINYINT      NOT NULL DEFAULT 0      COMMENT '0正常 1禁言 2封禁',
  ban_until         DATETIME     DEFAULT NULL            COMMENT '禁言/封禁到期时间',
  last_login_at     DATETIME     DEFAULT NULL            COMMENT '最近登录',
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_phone (phone),
  UNIQUE KEY uk_user_nickname (nickname),
  UNIQUE KEY uk_user_student_no (student_no),
  KEY idx_user_verify (verify_status, created_at),
  KEY idx_user_campus (campus_id, college),
  KEY idx_user_credit (credit_score DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

DROP TABLE IF EXISTS t_user_interest;
CREATE TABLE t_user_interest (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '用户ID',
  tag           VARCHAR(32)  NOT NULL                COMMENT '兴趣标签',
  weight        INT          NOT NULL DEFAULT 1      COMMENT '权重',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_interest (user_id, tag),
  KEY idx_interest_tag (tag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户兴趣标签';

DROP TABLE IF EXISTS t_friendship;
CREATE TABLE t_friendship (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '拥有者',
  friend_id     BIGINT UNSIGNED NOT NULL             COMMENT '好友',
  remark        VARCHAR(32)  DEFAULT NULL            COMMENT '备注名',
  group_name    VARCHAR(32)  DEFAULT '同学'          COMMENT '分组',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_friend (user_id, friend_id),
  KEY idx_friend_rev (friend_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='好友关系（双行对称存储）';

DROP TABLE IF EXISTS t_friend_request;
CREATE TABLE t_friend_request (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  from_user_id  BIGINT UNSIGNED NOT NULL             COMMENT '申请人',
  to_user_id    BIGINT UNSIGNED NOT NULL             COMMENT '被申请人',
  message       VARCHAR(128) DEFAULT NULL            COMMENT '附言',
  status        TINYINT      NOT NULL DEFAULT 0      COMMENT '0待处理 1已同意 2已拒绝 3已过期',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  handled_at    DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_freq_to (to_user_id, status, created_at DESC),
  KEY idx_freq_from (from_user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='好友申请';

DROP TABLE IF EXISTS t_block;
CREATE TABLE t_block (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '拉黑发起人',
  block_user_id BIGINT UNSIGNED NOT NULL             COMMENT '被拉黑',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_block (user_id, block_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='黑名单';

-- -----------------------------------------------------------------------------
-- 三、社区内容与互动
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS t_post;
CREATE TABLE t_post (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '动态ID',
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '作者',
  category_id   INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '分类板块',
  title         VARCHAR(64)  DEFAULT NULL            COMMENT '标题（可空）',
  content       TEXT         NOT NULL                COMMENT '正文',
  images        JSON         DEFAULT NULL            COMMENT '图片地址数组',
  campus_id     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '校区',
  building      VARCHAR(32)  DEFAULT NULL            COMMENT '楼栋',
  is_anonymous  TINYINT      NOT NULL DEFAULT 0      COMMENT '是否匿名（树洞）',
  visibility    TINYINT      NOT NULL DEFAULT 0      COMMENT '0公开 1仅好友 2仅自己',
  status        TINYINT      NOT NULL DEFAULT 1      COMMENT '0待审 1正常 2下架 3作者删除',
  audit_level   TINYINT      NOT NULL DEFAULT 0      COMMENT '0通过 1提醒 2复审 3拦截',
  audit_hits    VARCHAR(255) DEFAULT NULL            COMMENT '命中的敏感词',
  review_status TINYINT      NOT NULL DEFAULT 0      COMMENT '人工复核：0无需 1待复核 2已通过 3已驳回',
  like_count    INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '点赞数',
  comment_count INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '评论数',
  collect_count INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '收藏数',
  view_count    INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '浏览数',
  hot_score     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '热度分',
  is_top        TINYINT      NOT NULL DEFAULT 0      COMMENT '置顶',
  is_featured   TINYINT      NOT NULL DEFAULT 0      COMMENT '加精',
  -- 结构化帖子扩展（拼单/失物招领）
  extra         JSON         DEFAULT NULL            COMMENT '结构化扩展字段',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_post_feed (status, created_at DESC),
  KEY idx_post_cat (category_id, status, created_at DESC),
  KEY idx_post_user (user_id, status, created_at DESC),
  KEY idx_post_campus (campus_id, status, created_at DESC),
  KEY idx_post_hot (status, hot_score DESC, created_at DESC),
  KEY idx_post_review (review_status, id),
  FULLTEXT KEY ft_post_content (title, content) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='社区动态';

DROP TABLE IF EXISTS t_post_topic;
CREATE TABLE t_post_topic (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  post_id       BIGINT UNSIGNED NOT NULL,
  topic_id      BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_post_topic (post_id, topic_id),
  KEY idx_topic_post (topic_id, post_id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态-话题关联';

DROP TABLE IF EXISTS t_comment;
CREATE TABLE t_comment (
  id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '评论ID',
  post_id           BIGINT UNSIGNED NOT NULL             COMMENT '所属动态',
  user_id           BIGINT UNSIGNED NOT NULL             COMMENT '评论人',
  parent_id         BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '父评论，0为一级',
  root_id           BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '根评论，便于楼中楼聚合',
  reply_to_user_id  BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '被回复人',
  content           VARCHAR(500) NOT NULL                COMMENT '内容',
  like_count        INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '点赞数',
  status            TINYINT      NOT NULL DEFAULT 1      COMMENT '0待审 1正常 2下架 3折叠',
  audit_level       TINYINT      NOT NULL DEFAULT 0      COMMENT '审核级别',
  created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_cmt_post (post_id, status, created_at DESC),
  KEY idx_cmt_root (root_id, created_at),
  KEY idx_cmt_user (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评论与回复';

DROP TABLE IF EXISTS t_like;
CREATE TABLE t_like (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '点赞人',
  target_type   TINYINT      NOT NULL                COMMENT '1动态 2评论 3商品',
  target_id     BIGINT UNSIGNED NOT NULL             COMMENT '目标ID',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_like (user_id, target_type, target_id),
  KEY idx_like_target (target_type, target_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='点赞（唯一键防重）';

DROP TABLE IF EXISTS t_collect;
CREATE TABLE t_collect (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '收藏人',
  target_type   TINYINT      NOT NULL                COMMENT '1动态 2商品',
  target_id     BIGINT UNSIGNED NOT NULL             COMMENT '目标ID',
  folder        VARCHAR(32)  DEFAULT '默认收藏夹'    COMMENT '收藏夹',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_collect (user_id, target_type, target_id),
  KEY idx_collect_user (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收藏';

-- -----------------------------------------------------------------------------
-- 四、闲置交易
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS t_item;
CREATE TABLE t_item (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '商品ID',
  user_id         BIGINT UNSIGNED NOT NULL             COMMENT '卖家',
  category_id     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '类目',
  title           VARCHAR(64)  NOT NULL                COMMENT '标题',
  description     TEXT         NOT NULL                COMMENT '描述',
  images          JSON         DEFAULT NULL            COMMENT '图片数组',
  price           DECIMAL(10,2) NOT NULL DEFAULT 0     COMMENT '价格',
  original_price  DECIMAL(10,2) DEFAULT NULL           COMMENT '原价',
  negotiable      TINYINT      NOT NULL DEFAULT 1      COMMENT '可否议价',
  condition_level TINYINT      NOT NULL DEFAULT 9      COMMENT '成色 10全新 9几乎全新 8轻微使用 7明显使用 5能用',
  trade_mode      TINYINT      NOT NULL DEFAULT 0      COMMENT '0面交 1自提 2快递 3均可',
  campus_id       INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '校区',
  building        VARCHAR(32)  DEFAULT NULL            COMMENT '楼栋',
  status          TINYINT      NOT NULL DEFAULT 1      COMMENT '0待审 1在售 2已预订 3已售出 4已下架 5违规下架',
  audit_level     TINYINT      NOT NULL DEFAULT 0      COMMENT '审核级别',
  audit_hits      VARCHAR(255) DEFAULT NULL            COMMENT '命中词',
  review_status   TINYINT      NOT NULL DEFAULT 0      COMMENT '人工复核：0无需 1待复核 2已通过 3已驳回',
  view_count      INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '浏览数',
  want_count      INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '想要数',
  course_code     VARCHAR(32)  DEFAULT NULL            COMMENT '关联课程号（教材专用检索）',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_item_list (status, category_id, created_at DESC),
  KEY idx_item_price (status, price),
  KEY idx_item_user (user_id, status, created_at DESC),
  KEY idx_item_campus (campus_id, status, created_at DESC),
  KEY idx_item_course (course_code),
  KEY idx_item_review (review_status, id),
  FULLTEXT KEY ft_item (title, description) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='闲置商品';

DROP TABLE IF EXISTS t_order;
CREATE TABLE t_order (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '订单ID',
  order_no      VARCHAR(32)  NOT NULL                COMMENT '订单号',
  item_id       BIGINT UNSIGNED NOT NULL             COMMENT '商品',
  item_title    VARCHAR(64)  NOT NULL                COMMENT '商品标题快照',
  item_price    DECIMAL(10,2) NOT NULL DEFAULT 0     COMMENT '成交价快照',
  buyer_id      BIGINT UNSIGNED NOT NULL             COMMENT '买家',
  seller_id     BIGINT UNSIGNED NOT NULL             COMMENT '卖家',
  amount        DECIMAL(10,2) NOT NULL DEFAULT 0     COMMENT '订单金额',
  status        TINYINT      NOT NULL DEFAULT 0      COMMENT '0待卖家确认 1待面交 2已完成 3已取消 4已关闭(超时) 5纠纷中',
  verify_code   VARCHAR(12)  NOT NULL                COMMENT '面交核销码',
  verify_at     DATETIME     DEFAULT NULL            COMMENT '核销时间',
  cancel_reason VARCHAR(128) DEFAULT NULL            COMMENT '取消原因',
  remark        VARCHAR(255) DEFAULT NULL            COMMENT '买家留言',
  expire_at     DATETIME     DEFAULT NULL            COMMENT '超时关闭时间',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  KEY idx_order_buyer (buyer_id, status, created_at DESC),
  KEY idx_order_seller (seller_id, status, created_at DESC),
  KEY idx_order_item (item_id),
  KEY idx_order_expire (status, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交易订单';

DROP TABLE IF EXISTS t_review;
CREATE TABLE t_review (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  order_id      BIGINT UNSIGNED NOT NULL             COMMENT '订单',
  from_user_id  BIGINT UNSIGNED NOT NULL             COMMENT '评价人',
  to_user_id    BIGINT UNSIGNED NOT NULL             COMMENT '被评价人',
  score         TINYINT      NOT NULL DEFAULT 5      COMMENT '评分 1-5',
  content       VARCHAR(255) DEFAULT NULL            COMMENT '评价内容',
  tags          VARCHAR(128) DEFAULT NULL            COMMENT '标签，如"描述相符,爽快"',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review (order_id, from_user_id),
  KEY idx_review_to (to_user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交易评价';

DROP TABLE IF EXISTS t_dispute;
CREATE TABLE t_dispute (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  order_id      BIGINT UNSIGNED NOT NULL             COMMENT '订单',
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '发起人',
  reason        VARCHAR(255) NOT NULL                COMMENT '纠纷说明',
  evidence      JSON         DEFAULT NULL            COMMENT '凭证图片',
  status        TINYINT      NOT NULL DEFAULT 0      COMMENT '0待处理 1处理中 2已解决 3已驳回',
  handler_id    BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '处理人',
  handle_result VARCHAR(500) DEFAULT NULL            COMMENT '处理结果',
  handled_at    DATETIME     DEFAULT NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_dispute_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交易纠纷';

-- -----------------------------------------------------------------------------
-- 五、私信与通知
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS t_conversation;
CREATE TABLE t_conversation (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_a        BIGINT UNSIGNED NOT NULL             COMMENT '较小ID一方',
  user_b        BIGINT UNSIGNED NOT NULL             COMMENT '较大ID一方',
  last_msg_id   BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '最后一条消息',
  last_msg_text VARCHAR(128) DEFAULT NULL            COMMENT '最后一条摘要',
  last_msg_time DATETIME     DEFAULT NULL,
  a_unread      INT UNSIGNED NOT NULL DEFAULT 0      COMMENT 'a的未读数',
  b_unread      INT UNSIGNED NOT NULL DEFAULT 0      COMMENT 'b的未读数',
  a_deleted     TINYINT      NOT NULL DEFAULT 0      COMMENT 'a是否删除会话',
  b_deleted     TINYINT      NOT NULL DEFAULT 0      COMMENT 'b是否删除会话',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_conv (user_a, user_b),
  KEY idx_conv_a (user_a, last_msg_time DESC),
  KEY idx_conv_b (user_b, last_msg_time DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私信会话';

DROP TABLE IF EXISTS t_message;
CREATE TABLE t_message (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT UNSIGNED NOT NULL           COMMENT '会话',
  seq            BIGINT UNSIGNED NOT NULL            COMMENT '会话内单调递增序号',
  from_user_id   BIGINT UNSIGNED NOT NULL            COMMENT '发送者',
  to_user_id     BIGINT UNSIGNED NOT NULL            COMMENT '接收者',
  client_msg_id  VARCHAR(64)  NOT NULL               COMMENT '客户端消息ID（去重）',
  content_type   TINYINT      NOT NULL DEFAULT 1     COMMENT '1文字 2图片 3商品卡片',
  content        VARCHAR(2000) NOT NULL              COMMENT '内容或JSON',
  status         TINYINT      NOT NULL DEFAULT 1     COMMENT '0发送中 1已送达 2已读 3发送失败',
  read_at        DATETIME     DEFAULT NULL,
  created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_conv_seq (conversation_id, seq),
  UNIQUE KEY uk_msg_client (from_user_id, client_msg_id),
  KEY idx_msg_to (to_user_id, id),
  KEY idx_msg_conv (conversation_id, id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私信消息';

DROP TABLE IF EXISTS t_notification;
CREATE TABLE t_notification (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '接收人',
  type          TINYINT      NOT NULL                COMMENT '1点赞 2评论 3@ 4关注 5好友申请 6订单 7审核 8系统',
  title         VARCHAR(64)  NOT NULL                COMMENT '标题',
  content       VARCHAR(255) DEFAULT NULL            COMMENT '内容',
  target_type   TINYINT      NOT NULL DEFAULT 0      COMMENT '跳转目标类型',
  target_id     BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '跳转目标ID',
  from_user_id  BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '触发人',
  is_read       TINYINT      NOT NULL DEFAULT 0      COMMENT '已读',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_noti_user (user_id, is_read, created_at DESC),
  KEY idx_noti_clean (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知';

-- -----------------------------------------------------------------------------
-- 六、治理与审计
-- -----------------------------------------------------------------------------

DROP TABLE IF EXISTS t_sensitive_word;
CREATE TABLE t_sensitive_word (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  word          VARCHAR(64)  NOT NULL                COMMENT '词条',
  level         TINYINT      NOT NULL DEFAULT 1      COMMENT '1提醒 2复审 3拦截',
  category      VARCHAR(32)  DEFAULT NULL            COMMENT '分类：广告/违法/色情/代写/诈骗',
  enabled       TINYINT      NOT NULL DEFAULT 1      COMMENT '启用',
  hit_count     INT UNSIGNED NOT NULL DEFAULT 0      COMMENT '命中次数',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_word (word),
  KEY idx_word_level (level, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='敏感词库';

DROP TABLE IF EXISTS t_report;
CREATE TABLE t_report (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  reporter_id   BIGINT UNSIGNED NOT NULL             COMMENT '举报人',
  target_type   TINYINT      NOT NULL                COMMENT '1动态 2评论 3商品 4用户 5私信',
  target_id     BIGINT UNSIGNED NOT NULL             COMMENT '目标ID',
  reason_code   TINYINT      NOT NULL                COMMENT '1广告 2诈骗 3色情 4违法 5辱骂 6侵权 9其他',
  reason_text   VARCHAR(255) DEFAULT NULL            COMMENT '补充说明',
  evidence      JSON         DEFAULT NULL            COMMENT '证据图片',
  status        TINYINT      NOT NULL DEFAULT 0      COMMENT '0待处理 1已处理 2已驳回',
  handler_id    BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '处理人',
  handle_action VARCHAR(32)  DEFAULT NULL            COMMENT '处置动作：下架/禁言/封禁/驳回',
  handle_note   VARCHAR(255) DEFAULT NULL            COMMENT '处理说明（反馈给举报人）',
  handled_at    DATETIME     DEFAULT NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_report_status (status, created_at),
  KEY idx_report_target (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='举报';

DROP TABLE IF EXISTS t_audit_log;
CREATE TABLE t_audit_log (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  admin_id      BIGINT UNSIGNED NOT NULL             COMMENT '操作人',
  admin_name    VARCHAR(32)  DEFAULT NULL            COMMENT '操作人昵称快照',
  action        VARCHAR(64)  NOT NULL                COMMENT '动作：POST_OFFLINE/BAN_USER/…',
  target_type   VARCHAR(32)  DEFAULT NULL            COMMENT '对象类型',
  target_id     BIGINT UNSIGNED NOT NULL DEFAULT 0   COMMENT '对象ID',
  detail        VARCHAR(500) DEFAULT NULL            COMMENT '详情',
  ip            VARCHAR(45)  DEFAULT NULL            COMMENT '来源IP',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_audit_admin (admin_id, created_at DESC),
  KEY idx_audit_target (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理操作审计日志';

DROP TABLE IF EXISTS t_admin_role;
CREATE TABLE t_admin_role (
  id            INT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id       BIGINT UNSIGNED NOT NULL             COMMENT '管理员用户',
  role          VARCHAR(32)  NOT NULL                COMMENT 'SUPER_ADMIN / MODERATOR / SUPPORT',
  granted_by    BIGINT UNSIGNED NOT NULL DEFAULT 0,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_role (user_id, role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员角色（RBAC）';

SET FOREIGN_KEY_CHECKS = 1;

-- =============================================================================
--  初始化基础数据
-- =============================================================================

INSERT INTO t_campus (name, address, sort_no) VALUES
  ('明故宫校区', '南京市秦淮区御道街29号', 1),
  ('将军路校区', '南京市江宁区将军大道29号', 2),
  ('天目湖校区', '溧阳市滨河东路29号', 3);

INSERT INTO t_post_category (code, name, icon, sort_no) VALUES
  ('SELL',      '闲置出售', 'sell',    1),
  ('WANTED',    '求购',     'want',    2),
  ('HELP',      '求助问答', 'help',    3),
  ('GROUP',     '拼单拼车', 'group',   4),
  ('LOST',      '失物招领', 'lost',    5),
  ('ACTIVITY',  '校园活动', 'activity',6),
  ('TREEHOLE',  '树洞吐槽', 'tree',    7);

INSERT INTO t_item_category (parent_id, name, sort_no) VALUES
  (0, '教材书籍', 1), (0, '数码电子', 2), (0, '生活用品', 3),
  (0, '运动户外', 4), (0, '服饰美妆', 5), (0, '乐器文具', 6), (0, '其他', 99);

INSERT INTO t_sensitive_word (word, level, category) VALUES
  ('代写', 3, '代写'), ('代考', 3, '代写'), ('包过', 3, '代写'),
  ('刷单', 3, '诈骗'), ('博彩', 3, '违法'), ('赌博', 3, '违法'),
  ('香烟', 3, '违法'), ('电子烟', 3, '违法'), ('处方药', 3, '违法'),
  ('加微信', 1, '广告'), ('扫码进群', 2, '广告'), ('低价出', 1, '广告'),
  ('先付款', 2, '诈骗'), ('私下转账', 2, '诈骗'), ('点击链接', 2, '诈骗');

-- 初始化一个超级管理员（密码明文仅为说明，实际由程序写入 BCrypt 哈希）
INSERT INTO t_user (phone, password_hash, nickname, college, verify_status, credit_score, status)
VALUES ('18800000000', '$2a$10$PLACEHOLDER_REPLACE_BY_APP', 'admin', '计算机科学与技术学院', 2, 100, 0);
INSERT INTO t_admin_role (user_id, role)
SELECT id, 'SUPER_ADMIN' FROM t_user WHERE phone = '18800000000';
