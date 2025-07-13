package com.tianji.aigc.service.impl;

import cn.hutool.extra.spring.SpringUtil;
import com.tianji.aigc.agent.AbstractAgent;
import com.tianji.aigc.agent.Agent;
import com.tianji.aigc.enums.AgentTypeEnum;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.vo.ChatEventVO;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;


@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tj.ai",value = "chat-type",havingValue = "ROUTE")
public class AgentServiceImpl implements ChatService {
    @Override
    public Flux<ChatEventVO> chat(String question, String sessionId) {
        //思路：先把问题交给路由智能体，然后根据路由结果，调用对应的智能体进行处理
        //将路由结果尝试转化为AgentTypeEnum，如果转化成功，则说明需要路由到其他智能体处理；否则返回原始结果
        Agent routeAgent = findAgentByType(AgentTypeEnum.ROUTE);
        if(routeAgent==null){
            return null;
        }
        String routeResult = routeAgent.process(question, sessionId);   //路由智能体处理结果

        AgentTypeEnum agentType = AgentTypeEnum.agentNameOf(routeResult);   //路由智能体处理结果的类型
        Agent agent = findAgentByType(agentType);   //找到对应的智能体
        if(agent==null){
            //没有找到，返回原始结果
            return Flux.just(ChatEventVO.builder()
                            .eventData(routeResult)
                            .eventType(ChatEventTypeEnum.DATA.getValue())
                            .build(), AbstractAgent.STOP_EVENT);
        }
        //找到对应的智能体，获取智能体的处理结果
        return agent.processStream(routeResult,sessionId);
    }

    @Override
    public void stop(String sessionId) {
        Agent routeAgent = findAgentByType(AgentTypeEnum.ROUTE);
        if(routeAgent==null){
            return;
        }
        routeAgent.stop(sessionId);
    }

    @Override
    public String chatText(String question) {
        return "";
    }

    /**
     * 根据代理类型查找对应的Agent实例
     *
     * @param agentTypeEnum 要查找的代理类型
     * @return 与给定类型匹配的Agent实例，如果未找到或类型为null则返回null
     */
    private Agent findAgentByType(AgentTypeEnum agentTypeEnum) {
        //1.查找Spring容器中的所有的Agent实例
        Map<String, Agent> agents = SpringUtil.getBeansOfType(Agent.class);
        //2.找出所有的Agent实例，找到与给定类型匹配的实例
        for (Agent agent : agents.values()) {
            if(agent.getAgentType()==agentTypeEnum){
                //返回匹配的实例
                return agent;
            }
        }
        //3.未找到，返回null
        return null;
    }

}
