package com.tianji.aigc.controller;

import cn.hutool.core.collection.CollStreamUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/embedding")
@RequiredArgsConstructor
@Slf4j
public class EmbeddingController {
    private final VectorStore vectorStore;
    private final EmbeddingModel embeddingModel;


    /**
     * 保存文本到向量库
     * @param messages
     */
    @PostMapping
    public void saveVectorStore(@RequestParam("messages") List<String> messages){
        log.info("保存到向量数据库中，消息数据：{}",messages);
        //将数据装为Document对象
        List<Document> documentList = CollStreamUtil.toList(messages, message -> Document.builder()
                .text(message)
                .build());
        //保存到向量数据库中
        vectorStore.add(documentList);
        log.info("保存到向量数据库成功，数量：{}",messages.size());
    }


    /**
     * 文本转向量
     * @param message
     * @return
     */
    @GetMapping
    public EmbeddingResponse embed(@RequestParam("message") String message){
        return embeddingModel.embedForResponse(List.of(message));
    }


    /**
     * 内容搜索
     * @param message
     * @return
     */
    @GetMapping("/search")
    public List<Document> search(@RequestParam("message") String message){
        return vectorStore.similaritySearch(SearchRequest.builder()
                        .query(message)
                        .topK(5)
                        .build());
    }


    /**
     * 搜索全部
     * @return
     */
    @GetMapping("/search/all")
    public List<Document> searchAll(){
        return vectorStore.similaritySearch(SearchRequest.builder()
                .query("")
                .topK(999)
                .build());
    }


    /**
     * 删除向量数据库中的数据
     * @param ids
     */
    @DeleteMapping
    public void deleteVectorStore(@RequestParam("ids") List<String> ids){
        vectorStore.delete(ids);
    }



}
