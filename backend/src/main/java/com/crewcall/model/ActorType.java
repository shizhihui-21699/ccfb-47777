package com.crewcall.model;

/** 演员类型：成人主演/配角 与 童星（受每日拍摄时长上限约束）。 */
public enum ActorType {
    ADULT("成人演员"),
    CHILD("童星");

    private final String label;

    ActorType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
