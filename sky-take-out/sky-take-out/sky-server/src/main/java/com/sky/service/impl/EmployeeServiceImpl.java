package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.constant.PasswordConstant;
import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.dto.EmployeeDTO;
import com.sky.dto.EmployeeLoginDTO;
import com.sky.dto.EmployeePageQueryDTO;
import com.sky.dto.PasswordEditDTO;
import com.sky.entity.Employee;
import com.sky.exception.AccountLockedException;
import com.sky.exception.AccountNotFoundException;
import com.sky.exception.PasswordEditFailedException;
import com.sky.exception.PasswordErrorException;
import com.sky.mapper.EmployeeMapper;
import com.sky.result.PageResult;
import com.sky.service.EmployeeService;
import com.sky.utils.PasswordUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;


@Service
@Slf4j
public class EmployeeServiceImpl implements EmployeeService {

    /** 账号在窗口期内允许的最大失败次数 */
    private static final int MAX_FAILED_ATTEMPTS = 5;
    /** 失败计数窗口 / 锁定时间 */
    private static final long LOCK_WINDOW_MILLIS = TimeUnit.MINUTES.toMillis(10);

    /** 登录失败计数：key = 用户名，value = 失败信息（单实例内存即可，重启归零） */
    private final ConcurrentHashMap<String, FailedAttempt> failedAttempts = new ConcurrentHashMap<>();

    @Autowired
    private EmployeeMapper employeeMapper;

    /**
     * 员工登录
     *
     * @param employeeLoginDTO
     * @return
     */
    public Employee login(EmployeeLoginDTO employeeLoginDTO) {
        String username = employeeLoginDTO.getUsername();
        String password = employeeLoginDTO.getPassword();
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }

        //0、登录失败次数过多则暂时锁定，避免被暴力破解
        checkLocked(username);

        //1、根据用户名查询数据库中的数据
        Employee employee = employeeMapper.getByUsername(username);

        //2、处理各种异常情况（用户名不存在、密码不对、账号被锁定）
        if (employee == null) {
            recordFailure(username);
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
        //密码比对（PBKDF2，兼容历史无盐 MD5）
        if (!PasswordUtil.matches(password, employee.getPassword())) {
            recordFailure(username);
            throw new PasswordErrorException(MessageConstant.PASSWORD_ERROR);
        }

        if (Objects.equals(employee.getStatus(), StatusConstant.DISABLE)) {
            //账号被锁定
            throw new AccountLockedException(MessageConstant.ACCOUNT_LOCKED);
        }

        // 登录成功：清空失败计数；旧格式口令透明升级为 PBKDF2
        failedAttempts.remove(username);
        if (PasswordUtil.needsUpgrade(employee.getPassword())) {
            Employee upgrade = Employee.builder()
                    .id(employee.getId())
                    .password(PasswordUtil.encode(password))
                    .build();
            employeeMapper.updateById(upgrade);
            log.info("员工 {} 的密码已升级为 PBKDF2 存储", employee.getUsername());
        }

        //3、返回实体对象（不把密码摘要带出服务层）
        employee.setPassword(null);
        return employee;
    }

    /**
     * 检查账号是否因失败次数过多被临时锁定
     */
    private void checkLocked(String username) {
        FailedAttempt attempt = failedAttempts.get(username);
        if (attempt == null) {
            return;
        }
        long elapsed = System.currentTimeMillis() - attempt.firstFailureAt;
        if (elapsed > LOCK_WINDOW_MILLIS) {
            failedAttempts.remove(username);
            return;
        }
        if (attempt.count >= MAX_FAILED_ATTEMPTS) {
            long remainMinutes = Math.max(1, (LOCK_WINDOW_MILLIS - elapsed) / 60000);
            throw new AccountLockedException("密码错误次数过多，请 " + remainMinutes + " 分钟后再试");
        }
    }

    /**
     * 记录一次登录失败
     */
    private void recordFailure(String username) {
        failedAttempts.compute(username, (key, old) -> {
            long now = System.currentTimeMillis();
            if (old == null || now - old.firstFailureAt > LOCK_WINDOW_MILLIS) {
                return new FailedAttempt(now, 1);
            }
            return new FailedAttempt(old.firstFailureAt, old.count + 1);
        });
    }

    /** 单个账号的失败统计 */
    private static final class FailedAttempt {
        private final long firstFailureAt;
        private final int count;

        private FailedAttempt(long firstFailureAt, int count) {
            this.firstFailureAt = firstFailureAt;
            this.count = count;
        }
    }

    /**
     * 新增员工
     * @param employeeDTO
     */
    @Override
    public void save(EmployeeDTO employeeDTO) {
        Employee employee = new Employee();
       // 对象属性拷贝,简化代码
        BeanUtils.copyProperties(employeeDTO, employee);
        // 设置账号密码（PBKDF2 加密）
        employee.setPassword(PasswordUtil.encode(PasswordConstant.DEFAULT_PASSWORD));
        //设置账号状态
        employee.setStatus(StatusConstant.ENABLE);
        //保存员工数据
        employeeMapper.insert(employee);
    }

    /**
     * 分页查询
     * @param employeePageQueryDTO
     * @return
     */
    @Override
    public PageResult page(EmployeePageQueryDTO employeePageQueryDTO) {
        //分页查询
        PageHelper.startPage(employeePageQueryDTO.getPage(), employeePageQueryDTO.getPageSize());
        Page<Employee> page = employeeMapper.page(employeePageQueryDTO);
        // 不向前端返回密码摘要
        List<Employee> records = page.getResult();
        records.forEach(employee -> employee.setPassword(null));
        return new PageResult(page.getTotal(), records);
    }

    /**
     * 启用禁用员工账号
     * @param status
     * @param id
     */
    @Override
    public void startOrStop(Integer status, Long id) {
        Employee employee = Employee.builder()
                .status(status)
                .id(id)
                .build();
        employeeMapper.updateById(employee);
    }

    /**
     * 根据ID查询员工信息
     *
     * @param id
     * @return
     */
    @Override
    public Employee getById(Long id) {
        Employee employee = employeeMapper.getById(id);
        if (employee != null) {
            // 绝不把密码摘要返回给前端
            employee.setPassword(null);
        }
        return employee;
    }

    /**
     * 编辑员工信息
     * @param employeeDTO
     */
    @Override
    public void update(EmployeeDTO employeeDTO) {
        Employee employee = new Employee();
        BeanUtils.copyProperties(employeeDTO, employee);
        employeeMapper.updateById(employee);
    }

    /**
     * 修改当前登录员工的密码
     */
    @Override
    public void updatePassword(PasswordEditDTO passwordEditDTO) {
        if (passwordEditDTO.getNewPassword() == null || passwordEditDTO.getNewPassword().length() < 6) {
            throw new PasswordEditFailedException("新密码长度不能少于 6 位");
        }
        // 只允许修改当前登录账号自己的密码，忽略前端传入的 empId
        Long currentId = BaseContext.getCurrentId();
        Employee employee = employeeMapper.getById(currentId);
        if (employee == null) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
        if (!PasswordUtil.matches(passwordEditDTO.getOldPassword(), employee.getPassword())) {
            throw new PasswordEditFailedException(MessageConstant.PASSWORD_EDIT_FAILED + "：原密码不正确");
        }
        Employee update = Employee.builder()
                .id(currentId)
                .password(PasswordUtil.encode(passwordEditDTO.getNewPassword()))
                .build();
        employeeMapper.updateById(update);
        // 密码已变更，清空登录失败计数
        failedAttempts.remove(employee.getUsername());
        log.info("员工 {} 修改了登录密码", employee.getUsername());
    }
}
