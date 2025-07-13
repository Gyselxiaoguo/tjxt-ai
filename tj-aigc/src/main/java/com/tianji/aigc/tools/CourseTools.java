package com.tianji.aigc.tools;


import cn.hutool.core.map.MapUtil;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.tools.result.CourseInfo;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.course.CourseBaseInfoDTO;
import com.tianji.common.utils.BeanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
public class CourseTools {
    private final CourseClient courseClient;

    /**
     * 根据课程id查询课程信息
     *
     * @param courseId 课程id
     * @return 课程信息
     */
    @Tool(description = Constant.Tools.QUERY_COURSE_BY_ID)
    public CourseInfo queryCourseById(@ToolParam(description = Constant.ToolParams.COURSE_ID) Long courseId, ToolContext toolContext){
        if(courseId==null){
            return null;
        }
        CourseBaseInfoDTO courseBaseInfoDTO = courseClient.baseInfo(courseId, true);
        CourseInfo courseInfo = CourseInfo.of(courseBaseInfoDTO);
        //将结果存储到保持容器中
        String requestId = toolContext.getContext().get(Constant.REQUEST_ID).toString();
        String field = "courseInfo_" + courseId;
        ToolResultHolder.put(requestId,field,courseInfo);
        return courseInfo;
    }
}
