package com.tianji.promotion;

import cn.hutool.core.lang.hash.Hash;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.digest.HMac;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.promotion.utils.AESUtil;
import com.tianji.promotion.utils.Base32;
import com.tianji.promotion.utils.BitConverter;
import com.tianji.promotion.utils.CodeUtil;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@SpringBootTest
public class EncryptTest {
    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    public void testLua(){
        List<String> keys=List.of("name");

        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setResultType(Long.class);   //指定脚本返回值的Java类型
        script.setLocation(new ClassPathResource("unlock.lua"));    //指定lua脚本文件的加载路径
        Long res = redisTemplate.execute(script, keys, "Gysel");
        System.out.println(res);
    }

}
