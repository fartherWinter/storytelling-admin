# 核心系统管理服务 (storytelling-system)

## 服务简介

核心系统管理服务是 Storytelling 微服务架构中的基础服务，负责提供用户管理、角色权限、部门管理、菜单管理等核心系统功能。

## 功能特性

### 🔐 用户管理
- 用户增删改查
- 用户状态管理
- 密码重置
- 用户信息导出
- 用户权限分配

### 👥 角色管理
- 角色增删改查
- 角色权限分配
- 角色状态管理
- 用户角色授权
- 角色菜单权限管理

### 🏢 部门管理
- 部门树形结构管理
- 部门增删改查
- 部门状态管理
- 部门层级关系维护

### 📋 菜单管理
- 菜单树形结构管理
- 菜单增删改查
- 菜单权限控制
- 路由信息管理

## 技术栈

- **框架**: Spring Boot 3.x
- **服务发现**: Nacos
- **配置中心**: Nacos Config
- **数据库**: MySQL 8.0
- **缓存**: Redis
- **ORM**: MyBatis-Plus
- **链路追踪**: Spring Cloud Sleuth + Zipkin
- **API文档**: Swagger 3 + Knife4j
- **容器化**: Docker + Docker Compose

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.6+
- MySQL 8.0+
- Redis 6.0+
- Nacos 2.2+

### 本地开发

1. **克隆项目**
```bash
git clone <repository-url>
cd storytelling/storytelling-system
```

2. **配置数据库**
```sql
-- 创建数据库
CREATE DATABASE storytelling DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- 导入初始化脚本
source sql/init.sql
```

3. **修改配置**
```yaml
# application.yml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/storytelling
    username: your_username
    password: your_password
  redis:
    host: localhost
    port: 6379
  cloud:
    nacos:
      discovery:
        server-addr: localhost:8848
      config:
        server-addr: localhost:8848
```

4. **启动服务**
```bash
# Maven方式
mvn spring-boot:run

# 或使用启动脚本
# Windows
src/main/resources/start-system.bat

# Linux/Mac
chmod +x src/main/resources/start-system.sh
./src/main/resources/start-system.sh
```

### Docker部署

1. **构建镜像**
```bash
# 构建应用
mvn clean package -DskipTests

# 构建Docker镜像
docker build -t storytelling/system-service:1.0.0 .
```

2. **使用Docker Compose**
```bash
# 启动所有服务
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看日志
docker-compose logs -f storytelling-system

# 停止服务
docker-compose down
```

## 服务接口

### 访问地址

- **服务地址**: http://localhost:8081/system
- **API文档**: http://localhost:8081/system/swagger-ui.html
- **Knife4j文档**: http://localhost:8081/system/doc.html
- **健康检查**: http://localhost:8081/system/actuator/health
- **服务信息**: http://localhost:8081/system/actuator/info

### 主要接口

#### 用户管理
- `POST /system/user/page` - 用户列表分页查询
- `POST /system/user/info/{userId}` - 获取用户详情
- `POST /system/user/add` - 新增用户
- `POST /system/user/update` - 修改用户
- `POST /system/user/remove/{userIds}` - 删除用户
- `POST /system/user/resetPwd` - 重置密码
- `POST /system/user/changeStatus` - 修改用户状态

#### 角色管理
- `POST /system/role/page` - 角色列表分页查询
- `POST /system/role/info/{roleId}` - 获取角色详情
- `POST /system/role/add` - 新增角色
- `POST /system/role/update` - 修改角色
- `POST /system/role/remove/{roleIds}` - 删除角色
- `POST /system/role/changeStatus` - 修改角色状态

#### 部门管理
- `POST /system/dept/list` - 部门列表
- `POST /system/dept/info/{deptId}` - 获取部门详情
- `POST /system/dept/add` - 新增部门
- `POST /system/dept/update` - 修改部门
- `POST /system/dept/remove/{deptId}` - 删除部门
- `POST /system/dept/treeselect` - 部门树形选择器

#### 菜单管理
- `POST /system/menu/list` - 菜单列表
- `POST /system/menu/info/{menuId}` - 获取菜单详情
- `POST /system/menu/add` - 新增菜单
- `POST /system/menu/update` - 修改菜单
- `POST /system/menu/remove/{menuId}` - 删除菜单
- `POST /system/menu/getRouters` - 获取路由信息

## 配置说明

### 应用配置

```yaml
storytelling:
  system:
    name: 核心系统管理服务
    version: 1.0.0
    description: 提供用户管理、角色权限、部门管理等核心系统功能
    captcha-enabled: true          # 是否开启验证码
    password-encoder: bcrypt       # 密码加密方式
    default-password: 123456       # 默认密码
    default-avatar: /static/images/profile.jpg  # 默认头像
```

### 数据库配置

```yaml
spring:
  datasource:
    type: com.zaxxer.hikari.HikariDataSource
    driver-class-name: com.mysql.cj.jdbc.Driver
    url: jdbc:mysql://localhost:3306/storytelling
    username: root
    password: 123456
    hikari:
      minimum-idle: 5
      maximum-pool-size: 20
      connection-timeout: 30000
```

### Redis配置

```yaml
spring:
  redis:
    host: localhost
    port: 6379
    timeout: 10000ms
    lettuce:
      pool:
        max-active: 8
        max-idle: 8
        min-idle: 0
```

## 监控和运维

### 健康检查

```bash
# 检查服务健康状态
curl http://localhost:8081/system/actuator/health

# 检查服务信息
curl http://localhost:8081/system/actuator/info

# 检查指标
curl http://localhost:8081/system/actuator/metrics
```

### 日志管理

- **应用日志**: `logs/storytelling-system.log`
- **GC日志**: `logs/gc.log`
- **访问日志**: 通过Spring Boot Actuator查看

### 性能监控

- **Prometheus指标**: http://localhost:8081/system/actuator/prometheus
- **链路追踪**: Zipkin UI (http://localhost:9411)
- **JVM监控**: 通过Actuator端点获取

## 开发指南

### 代码结构

```
src/main/java/com/chennian/storytelling/system/
├── SystemServiceApplication.java     # 启动类
└── controller/                        # 控制器层
    ├── SystemUserController.java     # 用户管理
    ├── SystemRoleController.java     # 角色管理
    ├── SystemDeptController.java     # 部门管理
    └── SystemMenuController.java     # 菜单管理
```

### 开发规范

1. **接口设计**: 遵循RESTful API设计规范
2. **异常处理**: 统一异常处理和错误码
3. **日志记录**: 使用@EventTrack注解记录业务操作
4. **权限控制**: 使用@PreAuthorize注解进行权限验证
5. **参数验证**: 使用@Validated注解进行参数校验

### 扩展开发

1. **新增控制器**: 继承BaseController，使用统一的响应格式
2. **新增服务**: 实现对应的Service接口
3. **新增配置**: 在application.yml中添加相关配置
4. **新增权限**: 在菜单管理中配置相应的权限点

## 故障排查

### 常见问题

1. **服务启动失败**
   - 检查数据库连接配置
   - 检查Nacos服务是否正常
   - 查看启动日志排查具体错误

2. **接口调用失败**
   - 检查服务注册状态
   - 验证接口权限配置
   - 查看链路追踪信息

3. **性能问题**
   - 检查数据库连接池配置
   - 查看GC日志
   - 监控Redis连接状态

### 日志级别调整

```yaml
logging:
  level:
    com.chennian.storytelling: debug
    org.springframework.cloud: info
    org.springframework.web: info
```

## 版本历史

- **v1.0.0** (2024-12-19)
  - 初始版本发布
  - 实现用户、角色、部门、菜单管理功能
  - 支持Docker容器化部署
  - 集成Nacos服务发现和配置中心
  - 集成Zipkin链路追踪

## 贡献指南

1. Fork 项目
2. 创建特性分支 (`git checkout -b feature/AmazingFeature`)
3. 提交更改 (`git commit -m 'Add some AmazingFeature'`)
4. 推送到分支 (`git push origin feature/AmazingFeature`)
5. 打开 Pull Request

## 许可证

本项目采用 MIT 许可证 - 查看 [LICENSE](LICENSE) 文件了解详情

## 联系方式

- **作者**: chennian
- **邮箱**: chennian@storytelling.com
- **项目地址**: https://github.com/storytelling/storytelling-system