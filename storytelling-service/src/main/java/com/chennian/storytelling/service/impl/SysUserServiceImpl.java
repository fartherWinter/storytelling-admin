package com.chennian.storytelling.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.bo.SysUserSearchBo;
import com.chennian.storytelling.bean.dto.AppProfileDto;
import com.chennian.storytelling.bean.model.SysUser;
import com.chennian.storytelling.bean.model.SysUserPost;
import com.chennian.storytelling.bean.model.SysUserRole;
import com.chennian.storytelling.bean.param.UserProfileParam;
import com.chennian.storytelling.common.constant.UserConstants;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.exception.StorytellingBindException;
import com.chennian.storytelling.common.utils.PageParam;
import cn.dev33.satoken.stp.StpUtil;
import java.util.Arrays;
import java.util.Objects;
import com.chennian.storytelling.common.utils.SpringUtils;
import com.chennian.storytelling.common.utils.StringUtils;
import com.chennian.storytelling.dao.*;
import com.chennian.storytelling.dao.SysPostMapper;
import com.chennian.storytelling.dao.SysRoleMapper;
import com.chennian.storytelling.service.SysUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
* @author chen
* @description 针对表【sys_user(用户信息表)】的数据库操作Service实现
* @createDate 2025-05-06 19:11:49
*/
@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser>
    implements SysUserService{

    private final SysUserMapper sysUserMapper;



    private final SysUserPostMapper sysUserPostMapper;

    private final SysUserRoleMapper sysUserRoleMapper;

    @org.springframework.beans.factory.annotation.Autowired
    private SysRoleMapper sysRoleMapper;

    @org.springframework.beans.factory.annotation.Autowired
    private SysPostMapper sysPostMapper;



    public SysUserServiceImpl (SysUserMapper sysUserMapper, SysUserPostMapper sysUserPostMapper, SysUserRoleMapper sysUserRoleMapper) {
        this.sysUserMapper = sysUserMapper;

        this.sysUserPostMapper = sysUserPostMapper;
        this.sysUserRoleMapper = sysUserRoleMapper;

    }

    private static final String[] MOBILE_UNREAL = {"170", "162", "165", "171", "167"};

    @Override
    public List<SysUser> selectAllocatedList(SysUser user) {
        return sysUserMapper.selectAllocatedList(user);
    }

    @Override
    public List<SysUser> selectUnallocatedList(SysUser user) {
        return sysUserMapper.selectUnallocatedList(user);
    }

    @Override
    public IPage<SysUser> selectAllocatedPage(PageParam<SysUser> page, SysUser user) {
        if (user == null || user.getRoleId() == null) {
            throw new IllegalArgumentException("roleId must not be null");
        }
        return sysUserMapper.selectAllocatedPage(
                page,
                user.getRoleId(),
                user.getUserName(),
                user.getPhoneNumber(),
                SecurityUtils.getUserId());
    }

    @Override
    public IPage<SysUser> selectUnallocatedPage(PageParam<SysUser> page, SysUser user) {
        if (user == null || user.getRoleId() == null) {
            throw new IllegalArgumentException("roleId must not be null");
        }
        return sysUserMapper.selectUnallocatedPage(
                page,
                user.getRoleId(),
                user.getUserName(),
                user.getPhoneNumber(),
                SecurityUtils.getUserId());
    }

    @Override
    public SysUser selectUserByUserName(String userName) {
        return sysUserMapper.selectUserByName(userName);
    }

    /**
     * 通过用户ID查询用户
     *
     * @param userId 用户ID
     * @return 用户对象信息
     */
    @Override
    public SysUser selectUserById(Long userId) {
        SysUser user = sysUserMapper.selectUserById(userId);
        if (user != null) {
            user.setRoleIds(sysUserMapper.selectRoleIds(userId));
            user.setPostIds(sysUserMapper.selectPostIds(userId));
            if (user.getRoleIds().length > 0) user.setRoleId(user.getRoleIds()[0]);
            if (user.getPostIds().length > 0) user.setPostId(user.getPostIds()[0]);
        }
        return user;
    }

    @Override
    public String selectUserRoleGroup(String userName) {
        if (StringUtils.isEmpty(userName)) {
            return "";
        }
        return sysRoleMapper.selectRolesByUserName(userName).stream()
                .map(com.chennian.storytelling.bean.model.SysRole::getRoleName)
                .filter(StringUtils::isNotEmpty)
                .collect(java.util.stream.Collectors.joining(","));
    }

    @Override
    public String selectUserPostGroup(String userName) {
        if (StringUtils.isEmpty(userName)) {
            return "";
        }
        return sysPostMapper.selectPostsByUserName(userName).stream()
                .map(com.chennian.storytelling.bean.model.SysPost::getPostName)
                .filter(StringUtils::isNotEmpty)
                .collect(java.util.stream.Collectors.joining(","));
    }

    /**
     * 校验用户名称是否唯一
     *
     * @param sysUser 用户信息
     * @return 结果
     */
    @Override
    public boolean checkUserNameUnique(SysUser sysUser) {
        Long userId = StringUtils.isNull(sysUser.getUserId()) ? -1L : sysUser.getUserId();
        SysUser info = sysUserPostMapper.checkUserNameUnique(sysUser.getUserName());
        if (StringUtils.isNotNull(info) && info.getUserId().longValue() != userId.longValue()) {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验手机号码是否唯一
     *
     * @param user 用户信息
     * @return
     */
    @Override
    public boolean checkPhoneUnique(SysUser user) {
        Long userId = StringUtils.isNull(user.getUserId()) ? -1L : user.getUserId();
        SysUser info = sysUserMapper.checkPhoneUnique(user.getPhoneNumber());
        if (StringUtils.isNotNull(info) && info.getUserId().longValue() != userId.longValue()) {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;

    }

    /**
     * 校验email是否唯一
     *
     * @param user 用户信息
     * @return
     */
    @Override
    public boolean checkEmailUnique(SysUser user) {
        Long userId = StringUtils.isNull(user.getUserId()) ? -1L : user.getUserId();
        SysUser info = sysUserMapper.checkEmailUnique(user.getEmail());
        if (StringUtils.isNotNull(info) && info.getUserId().longValue() != userId.longValue()) {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验用户是否允许操作
     *
     * @param user 用户信息
     */
    @Override
    public void checkUserAllowed(SysUser user) {
        if (StringUtils.isNotNull(user.getUserId()) && user.isAdmin()) {
            throw new ServiceException("不允许操作超级管理员用户");
        }
    }

    /**
     * 校验用户是否有数据权限
     *
     * @param userId 用户id
     */
    @Override
    public void checkUserDataScope(Long userId) {
        Long actor = SecurityUtils.getUserId();
        if (!SecurityUtils.isAdmin(actor) && sysUserMapper.countAccessibleUsers(actor, userId) == 0) {
            throw new SecurityException("用户不在授权数据范围内");
        }
    }

    private void checkTarget(Long id) {
        if (id == null || SysUser.isAdmin(id) || id.equals(SecurityUtils.getUserId())) {
            throw new SecurityException("不允许修改管理员或当前账号");
        }
        checkUserDataScope(id);
    }

    private void checkDepartment(Long dept) {
        Long actor = SecurityUtils.getUserId();
        if (dept != null && !SysUser.isAdmin(actor) && !sysUserMapper.accessibleDepts(actor).contains(dept)) {
            throw new SecurityException("部门不在授权数据范围内");
        }
    }

    /**
     * 新增保存用户信息
     *
     * @param user 用户信息
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertUser(SysUser user) {
        checkDepartment(user.getDeptId());
        user.setUserId(null);
        user.setPassword(SysPasswords.encode(user.getPassword()));
        user.setSalt("");
        int rows = sysUserMapper.insertUser(user);
        //新增用户岗位关联
        insertUserPost(user);
        //新增用户与角色管理
        insertUserRole(user);
        return rows;
    }

    /**
     * 新增用户角色信息
     *
     * @param user 用户对象
     */
    private void insertUserRole(SysUser user) {
        Long[] roles = assignments(user.getRoleIds(), user.getRoleId());
        if (Arrays.asList(roles).contains(1L)) throw new SecurityException("不能分配内置管理员角色");
        this.insertUserRole(user.getUserId(), roles);
    }

    private Long[] assignments(Long[] many, Long single) {
        Long[] ids = many == null ? new Long[]{single} : many;
        return Arrays.stream(ids).filter(Objects::nonNull).distinct().toArray(Long[]::new);
    }

    /**
     * 新增用户角色信息
     *
     * @param userId  用户ID
     * @param roleIds 角色组
     */
    public void insertUserRole(Long userId, Long[] roleIds) {
        if (StringUtils.isNotEmpty(roleIds)) {
            // 新增用户与角色管理
            List<SysUserRole> list = new ArrayList<SysUserRole>(roleIds.length);
            for (Long roleId : roleIds) {
                SysUserRole ur = new SysUserRole();
                ur.setUserId(userId);
                ur.setRoleId(roleId);
                list.add(ur);
            }
            sysUserRoleMapper.batchUserRole(list);
        }
    }

    /**
     * 新增用户角色信息
     *
     * @param userId 用户ID
     * @param roleId 角色组
     */
    public void insertUserRole(Long userId, Long roleId) {
        SysUserRole userRole = new SysUserRole();
        userRole.setUserId(userId);
        userRole.setRoleId(roleId);
        sysUserRoleMapper.insert(userRole);
    }

    /**
     * 新增用户岗位信息
     *
     * @param user 用户对象
     */
    private void insertUserPost(SysUser user) {
        List<SysUserPost> rows = new ArrayList<>();
        for (Long id : assignments(user.getPostIds(), user.getPostId())) {
            SysUserPost row = new SysUserPost();
            row.setUserId(user.getUserId());
            row.setPostId(id);
            rows.add(row);
        }
        if (!rows.isEmpty()) sysUserPostMapper.batchUserPost(rows);
    }

    @Override
    public boolean registerUser(SysUser sysUser) {
        sysUser.setPassword(SysPasswords.encode(sysUser.getPassword()));
        sysUser.setSalt("");
        return sysUserMapper.insertUser(sysUser) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateUser(SysUser user) {
        Long userId = user.getUserId();
        checkTarget(userId);
        checkDepartment(user.getDeptId());
        user.setPassword(null);
        user.setSalt(null);
        if (user.getRoleIds() != null || user.getRoleId() != null) {
            sysUserRoleMapper.deleteUserRoleByUserId(userId);
            insertUserRole(user);
        }
        if (user.getPostIds() != null || user.getPostId() != null) {
            sysUserPostMapper.deleteUserPostByUserId(userId);
            insertUserPost(user);
        }
        int updated = sysUserMapper.updateUser(user);
        if (updated == 0) throw new StorytellingBindException("用户不存在");
        if (user.getStatus() != null && user.getStatus() != 0) StpUtil.logout(userId);
        return updated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void insertUserAuth(Long userId, Long[] roleIds) {
        checkTarget(userId);
        SysUser user = new SysUser();
        user.setUserId(userId);
        user.setRoleIds(roleIds);
        sysUserRoleMapper.deleteUserRoleByUserId(userId);
        insertUserRole(user);
    }

    /**
     * 修改用户状态
     *
     * @param user 用户信息
     * @return
     */
    @Override
    public int updateUserStatus(SysUser user) {
        checkTarget(user.getUserId());
        if (user.getStatus() == null || (user.getStatus() != 0 && user.getStatus() != 1)) {
            throw new StorytellingBindException("用户状态无效");
        }
        SysUser change = new SysUser();
        change.setUserId(user.getUserId());
        change.setStatus(user.getStatus());
        change.setUpdateBy(SecurityUtils.getUserName());
        int rows = sysUserMapper.updateUser(change);
        if (user.getStatus() != 0) StpUtil.logout(user.getUserId());
        return rows;
    }

    /**
     * 修改用户的基本信息
     *
     * @param user 用户信息
     * @return
     */
    @Override
    public int updateUserProfile(SysUser user) {
        return sysUserMapper.updateUser(user);
    }

    @Override
    public boolean updateUserAvatar(String userName, String avatar) {
        if (StringUtils.isEmpty(userName) || StringUtils.isEmpty(avatar)) {
            return false;
        }
        return sysUserMapper.updateUserAvatar(userName, avatar) > 0;
    }


    /**
     * 重置用户密码
     */
    @Override
    public int resetUserPwd(String userName, String password) {
        SysUser user = sysUserMapper.selectUserByName(userName);
        if (user == null) throw new StorytellingBindException("用户不存在");
        checkTarget(user.getUserId());
        int rows = sysUserMapper.resetUserPwd(userName, SysPasswords.encode(password));
        StpUtil.logout(user.getUserId());
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteUserById(Long userId) {
        return deleteUserByIds(new Long[]{userId});
    }

    /**
     * 批量删除用户信息
     *
     * @param userIds 需要删除的用户ID
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteUserByIds(Long[] userIds) {
        for (Long id : userIds) checkTarget(id);
        for (Long id : userIds) StpUtil.logout(id);
        //删除用户与角色关联
        sysUserRoleMapper.deleteUserRole(userIds);
        //删除用户与岗位关联
        sysUserPostMapper.deleteUserPost(userIds);
        return sysUserMapper.deleteUserByIds(userIds);
    }

    @Override
    public String importUser(List<SysUser> userList, Boolean isUpdateSupport, String operName) {
        if (userList == null || userList.isEmpty()) {
            return "导入用户数据为空";
        }
        int success = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        boolean updateSupport = Boolean.TRUE.equals(isUpdateSupport);
        for (SysUser source : userList) {
            if (source == null || StringUtils.isEmpty(source.getUserName())) {
                skipped++;
                errors.add("存在缺少登录账号的记录");
                continue;
            }
            try {
                SysUser existing = sysUserMapper.selectUserByName(source.getUserName());
                if (existing != null) {
                    if (!updateSupport) {
                        skipped++;
                        errors.add(source.getUserName() + " 已存在");
                        continue;
                    }
                    source.setUserId(existing.getUserId());
                    source.setUpdateBy(operName);
                    updateUser(source);
                } else {
                    source.setCreateBy(operName);
                    if (StringUtils.isEmpty(source.getPassword())) {
                        source.setPassword("123456");
                    }
                    insertUser(source);
                }
                success++;
            } catch (RuntimeException ex) {
                skipped++;
                errors.add(source.getUserName() + ": " + ex.getMessage());
            }
        }
        StringBuilder result = new StringBuilder("成功导入 ").append(success).append(" 条");
        if (skipped > 0) {
            result.append("，跳过 ").append(skipped).append(" 条");
            if (!errors.isEmpty()) {
                result.append("（").append(String.join("；", errors)).append("）");
            }
        }
        return result.toString();
    }


    @Override
    public List<SysUser> selectUserList(SysUser user) {
        SysUserSearchBo search = new SysUserSearchBo();
        if (user != null) {
            search.setUserName(user.getUserName());
            search.setDeptId(user.getDeptId());
            search.setPhoneNumber(user.getPhoneNumber());
            search.setStatus(user.getStatus() == null ? null : String.valueOf(user.getStatus()));
        }
        IPage<SysUser> page = new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 10000);
        return findByPage(page, search).getRecords();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public IPage<SysUser> findByPage(IPage<SysUser> page, SysUserSearchBo sysUserSearchBo) {
        return sysUserMapper.findByPage(page, sysUserSearchBo, SecurityUtils.getUserId());
    }

    /**
     * 获取用户信息
     */
    @Override
    public AppProfileDto getProfileInfo(int userId) {
        AppProfileDto appProfileDto = sysUserMapper.getProfileInfo(userId);
        return appProfileDto;
    }

    /**
     * 修改用户密码信息
     */
    @Override
    public Integer revisePwd(Integer userId, String oldPassword, String newPassword) {
        SysUser user = sysUserMapper.selectById(userId);
        if (StringUtils.isNull(user)) {
            throw new StorytellingBindException("用户状态失效，请重新登陆");
        }
        if (!SysPasswords.verify(user, oldPassword)) {
            throw new StorytellingBindException("旧密码错误");
        }
        int rows = sysUserMapper.resetUserPwd(user.getUserName(), SysPasswords.encode(newPassword));
        StpUtil.logout(user.getUserId());
        return rows;
    }

    /**
     * 修改用户信息
     */
    @Override
    public Integer reviseUserProfile(UserProfileParam userProfileParam) {
        SysUser user = sysUserMapper.selectById(Long.valueOf(SecurityUtils.getUser()));
        user.setUserName(userProfileParam.getUserName());
        user.setPhoneNumber(userProfileParam.getPhoneNumber());
        user.setEmail(userProfileParam.getEmail());
        return sysUserMapper.updateUser(user);
    }
}




