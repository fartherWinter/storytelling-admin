package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chennian.storytelling.bean.bo.SysUserSearchBo;
import com.chennian.storytelling.bean.dto.AppProfileDto;
import com.chennian.storytelling.bean.model.SysUser;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
* @author chen
*
* @createDate 2025-05-06 19:11:49
*
*/
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    SysUser selectUserByName(@Param("username") String username);
    /**
     * 修改用户信息
     *
     * @param user 用户信息
     * @return 结果
     */
    public int updateUser(SysUser user);
    /**
     * 根据条件分页查询用户列表
     *
     * @param sysUser 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUserList(SysUser sysUser);

    /**
     * 根据条件分页查询已配用户角色列表
     *
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectAllocatedList(SysUser user);

    /**
     * 根据条件分页查询未分配用户角色列表
     *
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUnallocatedList(SysUser user);

    /**
     * 分页查询已分配到角色的用户。
     */
    IPage<SysUser> selectAllocatedPage(IPage<SysUser> page,
                                       @Param("roleId") Long roleId,
                                       @Param("userName") String userName,
                                       @Param("phoneNumber") String phoneNumber,
                                       @Param("actor") Long actor);

    /**
     * 分页查询尚未分配到角色的用户。
     */
    IPage<SysUser> selectUnallocatedPage(IPage<SysUser> page,
                                         @Param("roleId") Long roleId,
                                         @Param("userName") String userName,
                                         @Param("phoneNumber") String phoneNumber,
                                         @Param("actor") Long actor);

    /**
     * 通过用户名查询用户
     *
     * @param userName 用户名
     * @return 用户对象信息
     */
    public SysUser selectUserByUserName(String userName);

    /**
     * 通过用户ID查询用户
     *
     * @param userId 用户ID
     * @return 用户对象信息
     */
    public SysUser selectUserById(Long userId);

    /**
     * 新增用户信息
     *
     * @param user 用户信息
     * @return 结果
     */
    public int insertUser(SysUser user);



    /**
     * 修改用户头像
     *
     * @param userName 用户名
     * @param avatar   头像地址
     * @return 结果
     */
    public int updateUserAvatar(@Param("userName") String userName, @Param("avatar") String avatar);

    /**
     * 重置用户密码
     *
     * @param userName 用户名
     * @param password 密码
     * @return 结果
     */
    public int resetUserPwd(@Param("userName") String userName, @Param("password") String password);

    /**
     * 通过用户ID删除用户
     *
     * @param userId 用户ID
     * @return 结果
     */
    public int deleteUserById(Long userId);

    /**
     * 批量删除用户信息
     *
     * @param userIds 需要删除的用户ID
     * @return 结果
     */
    public int deleteUserByIds(Long[] userIds);

    /**
     * 校验用户名称是否唯一
     *
     * @param userName 用户名称
     * @return 结果
     */
    public SysUser checkUserNameUnique(String userName);

    /**
     * 校验手机号码是否唯一
     *
     * @param phoneNumber 手机号码
     * @return 结果
     */
    public SysUser checkPhoneUnique(String phoneNumber);

    /**
     * 校验email是否唯一
     *
     * @param email 用户邮箱
     * @return 结果
     */
    public SysUser checkEmailUnique(String email);


    IPage<SysUser> findByPage(IPage<SysUser> page, @Param("params") SysUserSearchBo sysUserSearchBo,
                               @Param("actor") Long actor);

    int countAccessibleUsers(@Param("actor") Long actor, @Param("target") Long target);
    List<Long> accessibleDepts(@Param("actor") Long actor);

    @org.apache.ibatis.annotations.Select("SELECT post_id FROM sys_user_post WHERE user_id = #{userId} ORDER BY post_id")
    Long[] selectPostIds(Long userId);

    @org.apache.ibatis.annotations.Select("SELECT role_id FROM sys_user_role WHERE user_id = #{userId} ORDER BY role_id")
    Long[] selectRoleIds(Long userId);

    /**
     * 获取用户信息
     */
    AppProfileDto getProfileInfo(@Param("userId") int userId);
}




