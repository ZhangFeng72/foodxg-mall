package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.google.gson.JsonObject;
import com.sky.constant.MessageConstant;
import com.sky.dto.UserLoginDTO;
import com.sky.entity.User;
import com.sky.exception.LoginFailedException;
import com.sky.mapper.UserMapper;
import com.sky.properties.WeChatProperties;
import com.sky.service.UserService;
import com.sky.utils.HttpClientUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@Slf4j
public class UserServiceImpl implements UserService {

    @Autowired
    private WeChatProperties weChatProperties;
    @Autowired
    private UserMapper userMapper;

    /**
     * 是否允许免微信登录（仅用于本地联调与演示环境）。
     * 生产环境必须保持关闭，否则任何人都可以伪造身份登录。
     */
    @Value("${sky.dev-login.enabled:false}")
    private boolean devLoginEnabled;

    // 微信登录接口常量
    private static final String WX_LOGIN_URL = "https://api.weixin.qq.com/sns/jscode2session";

    /** dev_ 之后只允许这些字符，避免写入异常的 openid */
    private static final Pattern DEV_CODE_SUFFIX = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    @Override
    public User wxLogin(UserLoginDTO userLoginDTO) {

        String openid = getOpenid(userLoginDTO.getCode());
        // 判断openid是否为空
        if (openid == null) {
            throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
        }
        // 判断当前用户是否为新用户
        User user = userMapper.getByOpenid(openid);
        //若是新用户，自动完成注册
        if (user == null) {
            user = User.builder()
                    .openid(openid)
                    .createTime(LocalDateTime.now())
                    .build();
            try {
                userMapper.insert(user);
            } catch (DuplicateKeyException ex) {
                // 并发首次登录时另一个请求已插入同 openid，重新读取即可
                user = userMapper.getByOpenid(openid);
                if (user == null) {
                    throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
                }
            }
        }
        // 返回用户信息
        return user;
    }

    /**
     * 微信登录，获取openid
     * @param code
     * @return
     */
    private String getOpenid(String code) {

        // 开发模式：小程序/H5 本地联调时绕开微信服务器，code 以 dev_ 开头即可。
        // 必须显式开启 sky.dev-login.enabled，生产环境默认关闭。
        if (code != null && code.startsWith("dev_")) {
            String suffix = code.substring(4);
            if (!devLoginEnabled || !DEV_CODE_SUFFIX.matcher(suffix).matches()) {
                throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
            }
            log.debug("开发模式登录，跳过微信接口");
            return "openid_" + suffix;
        }

        //封装微信登录需要的参数
        Map<String, String> paramMap = new HashMap<>();
        paramMap.put("appid", weChatProperties.getAppid());
        paramMap.put("secret", weChatProperties.getSecret());
        paramMap.put("js_code", code);
        paramMap.put("grant_type", "authorization_code");
        // 调用微信接口
        String json = HttpClientUtil.doGet(WX_LOGIN_URL, paramMap);
        // 解析微信接口返回的json字符串,获取openid
        JSONObject jsonObject = JSON.parseObject(json);
        return jsonObject.getString("openid");
    }
}
