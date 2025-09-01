package org.example.fluqa.service;

import org.example.fluqa.model.Answer;
import org.example.fluqa.util.TextUtils;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class QaService {

    private final IndexService indexService;

    public QaService(IndexService indexService) {
        this.indexService = indexService;
    }

    public Answer ask(String question) {
        String q = Optional.ofNullable(question).orElse("").trim();
        if (q.isEmpty()) {
            return new Answer(question, "请描述您关于流感的具体问题，例如：流感有什么症状？如何预防？");
        }

        // 规则问答（示例）
        String rule = ruleBasedAnswer(q);
        if (rule != null) {
            Answer a = new Answer(question, rule);
            return a;
        }

        try {
            var hits = indexService.search(q, 5);
            if (hits.isEmpty()) {
                return new Answer(question, "暂未在知识库中找到相关信息。请尝试更换问题表述或点击“更新知识库”后再试。");
            }

            // 将多条命中文档的摘要合并成回答
            StringBuilder sb = new StringBuilder();
            int count = 0;
            for (var hit : hits) {
                if (count >= 3) break;
                String snippet = hit.snippet != null ? hit.snippet : TextUtils.truncate(hit.content, 200);
                if (snippet != null && !snippet.isBlank()) {
                    if (sb.length() > 0) sb.append(" ");
                    sb.append(snippet);
                    if (!snippet.endsWith("。") && !snippet.endsWith("！") && !snippet.endsWith("？")) {
                        sb.append("。");
                    }
                    count++;
                }
            }
            String answerText = sb.length() > 0 ? sb.toString() :
                    "已检索到相关资料，但无法生成有效摘要。请换一种问法或查看来源链接。";

            Answer ans = new Answer(question, answerText);

            ans.setSources(hits.stream().limit(5).map(h ->
                    new Answer.Source(
                            h.title == null || h.title.isBlank() ? "(无标题)" : h.title,
                            h.url,
                            h.snippet,
                            h.score
                    )
            ).collect(Collectors.toList()));

            return ans;
        } catch (Exception e) {
            return new Answer(question, "查询处理出现问题：" + e.getMessage());
        }
    }

    private String ruleBasedAnswer(String q) {
        String low = q.toLowerCase(Locale.ROOT);

        // 简单规则库（可扩展）
        if (q.contains("流感是什么") || q.contains("流感是个什么") || low.contains("what is influenza") || q.contains("什么是流感")) {
            return "流感（Influenza）是由流感病毒引起的急性呼吸道传染病，具有传染性强、传播速度快的特点，常见症状包括发热、咳嗽、咽痛、肌肉酸痛、乏力等。高危人群（如老年人、孕妇、慢性病患者）更易出现并发症。";
        }
        if (q.contains("典型症状") || q.contains("有什么症状") || q.contains("症状有哪些") || low.contains("symptom")) {
            return "典型症状通常包括：突然发热、干咳或咳痰、咽痛、流涕或鼻塞、肌肉或关节酸痛、头痛、极度疲倦，有时伴随恶心、呕吐或腹泻（儿童更常见）。如出现呼吸困难、持续高热等严重症状，应及时就医。";
        }
        if (q.contains("多喝水") || q.contains("喝水有帮助") || q.contains("喝水") || low.contains("drink water")) {
            return "适当补充水分有助于缓解因发热与出汗导致的脱水，能改善咽喉不适和黏膜湿润，但“多喝水”并不能直接杀灭或清除流感病毒。请结合休息、对症治疗及遵医嘱用药，必要时就医。";
        }
        if (q.contains("睡得很晚") || q.contains("熬夜") || q.contains("夜猫子") || low.contains("stay up late")) {
            return "长期熬夜会削弱免疫功能，增加感染风险与延长病程。建议保证规律作息与充足睡眠（成年人通常建议7–9小时），这有助于预防呼吸道感染并促进康复。";
        }
        if (q.contains("如何预防") || q.contains("怎样预防") || q.contains("怎么预防") || low.contains("prevent")) {
            return "预防要点：接种流感疫苗（每年更新配方）；勤洗手、注意咳嗽礼仪；通风换气、避免在高发季与密闭人群聚集场所久留；出现不适时居家休息、佩戴口罩；均衡饮食、规律作息、适当运动以提升免疫力。";
        }
        if (q.contains("是否需要就医") || q.contains("要不要去医院") || q.contains("什么时候就医") || low.contains("see a doctor")) {
            return "若出现持续高热不退、呼吸困难、胸痛、意识障碍、严重脱水，或属于高风险人群（婴幼儿、孕妇、老年人、免疫低下者、慢性基础病患者）且症状明显，应及时就医并遵医嘱处理。";
        }

        return null;
    }
}
