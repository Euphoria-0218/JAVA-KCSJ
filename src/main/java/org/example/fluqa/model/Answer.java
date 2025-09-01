package org.example.fluqa.model;

import java.util.ArrayList;
import java.util.List;

public class Answer {
    public static class Source {
        private String title;
        private String url;
        private String snippet;
        private float score;

        public Source() {}
        public Source(String title, String url, String snippet, float score) {
            this.title = title;
            this.url = url;
            this.snippet = snippet;
            this.score = score;
        }
        public String getTitle() { return title; }
        public String getUrl() { return url; }
        public String getSnippet() { return snippet; }
        public float getScore() { return score; }
        public void setTitle(String title) { this.title = title; }
        public void setUrl(String url) { this.url = url; }
        public void setSnippet(String snippet) { this.snippet = snippet; }
        public void setScore(float score) { this.score = score; }
    }

    private String question;
    private String answer;
    private List<Source> sources = new ArrayList<>();

    public Answer() {}

    public Answer(String question, String answer) {
        this.question = question;
        this.answer = answer;
    }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public List<Source> getSources() { return sources; }
    public void setSources(List<Source> sources) { this.sources = sources; }
}
