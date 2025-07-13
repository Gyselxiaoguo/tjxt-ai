package com.tianji.aigc.agent;

import cn.hutool.core.map.MapUtil;
import com.alibaba.dashscope.app.Application;
import com.alibaba.dashscope.app.ApplicationParam;
import com.alibaba.dashscope.app.ApplicationResult;
import com.alibaba.dashscope.utils.JsonUtils;
import io.reactivex.Flowable;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class AppTest {

    @Test
    public void testAppCall() throws Exception {
        // 构造业务参数
        String token = "eyJ0eXAiOiJKV1QiLCJhbGciOiJSUzI1NiJ9.eyJ1c2VyIjp7InVzZXJJZCI6Miwicm9sZUlkIjoyLCJyZW1lbWJlck1lIjpmYWxzZX0sImV4cCI6MTc4Mjg4NTU1NX0.c_Wa9Txru1SUxdP3HUBvy9tUH8WBlDhZZO4Y97yUA9IOFF2xk2OKFnvIxMIvYrMLeAW7FSmTGjFTgVa9VWOq6RHscjpFvO_EFugjbVCgj1icx_9_bkVF-ud7qncC1svxKHcZJBrLgLFgMWDXqndCtB8fJHcNy3SrsXTHKwHnFusb2Tl1P2lJLpLjR8isXGCHgU24Jfcfsd-UBHMsKuhSNMnRTm5z9hpgkGLnXzGdpXQdwoI65ZItwlfjVxY3T7R_5BgVgjwEMeaZFUGNCEn1RUKLBxOoHU3GkpY0XxxJ5EYc4B4Iah9jYSltXsFkz7lKwwf0MbXo9O1gn0SjDsCc8Q";
        Map<String, Object> bizParams = MapUtil.<String, Object>builder()
                .put("user_defined_tokens", MapUtil.of("tool_2b854be5-3908-4f52-80dc-c8642f24b5b5", // 工具id
                        MapUtil.of("user_token", token)))
                .build();

        // bizParams.add("user_defined_tokens", JsonObject);
        ApplicationParam param = ApplicationParam.builder()
                // 若没有配置环境变量，可用百炼API Key将下行替换为：.apiKey("sk-xxx")。但不建议在生产环境中直接将API Key硬编码到代码中，以减少API Key泄露风险。
                .apiKey(System.getenv("ALIYUN_API_KEY"))
                .appId("ae4ae5b8cdf0471484081297b10b67b2") // 智能体id
                .prompt("课程推荐，20岁，本科，没有编程基础，对java感兴趣")
                .incrementalOutput(true) // 开启增量输出
                .bizParams(JsonUtils.toJsonObject(bizParams))
                .build();

        Application application = new Application();
        Flowable<ApplicationResult> result = application.streamCall(param);

        // 阻塞式的打印内容
        result.blockingForEach(data -> {
            System.out.printf("%s\n",data.getOutput().getText());
        });

    }

}
