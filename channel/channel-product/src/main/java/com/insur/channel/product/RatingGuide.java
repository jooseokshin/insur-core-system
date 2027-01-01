package com.insur.channel.product;

import java.util.List;
import java.util.Map;

/**
 * 보험종목별로 고객에게 물어야 하는 요율 입력. 기간계 필수 요율 정책(TB_PRM_FACTOR_POLICY 시드)과 맞춘다.
 * 나이(driverAge, insuredAge)는 로그인한 고객이면 생년월일과 보험 시작일로 채널계가 계산해 넣는다
 * (다이렉트는 계약자 = 피보험자 = 운전자 본인만 받는다). 로그인 전 견적과 MCP 견적은 나이를 입력받는다.
 */
public final class RatingGuide {

    private RatingGuide() {
    }

    /** 입력 항목 (key 는 기간계 RatingInput 필드명) */
    public record Field(String key, String label, String type, List<Option> options, Integer min, Integer max, boolean derivedFromBirth) {
    }

    public record Option(String code, String name) {
    }

    private static final Field DRIVER_AGE = new Field("driverAge", "운전자 만 나이", "number", List.of(), 18, 99, true);
    private static final Field INSURED_AGE = new Field("insuredAge", "피보험자 만 나이", "number", List.of(), 19, 79, true);
    private static final Field DISCOUNT = new Field("discountGrade", "할인할증 등급", "select", List.of(
            new Option("1", "1등급 (최우량 할인)"), new Option("2", "2등급 (우량 할인)"), new Option("3", "3등급 (기본)"),
            new Option("4", "4등급 (할증)"), new Option("5", "5등급 (고할증)")), null, null, false);
    private static final Field STRUCTURE = new Field("structureGrade", "건물 구조 등급", "select", List.of(
            new Option("1", "1급 (내화구조)"), new Option("2", "2급 (준내화구조)"), new Option("3", "3급 (비내화구조)")), null, null, false);
    private static final Field REGION = new Field("travelRegion", "여행 지역", "select", List.of(
            new Option("ASIA", "아시아"), new Option("EUROPE", "유럽"), new Option("AMERICA", "미주"), new Option("ETC", "그 밖")),
            null, null, false);

    private static final Map<String, List<Field>> FIELDS = Map.of(
            "01", List.of(DRIVER_AGE, DISCOUNT),
            "02", List.of(STRUCTURE),
            "03", List.of(DRIVER_AGE),
            "04", List.of(REGION, INSURED_AGE),
            "05", List.of(INSURED_AGE));

    public static final Map<String, String> CLASS_NAMES = Map.of(
            "01", "자동차", "02", "화재", "03", "운전자", "04", "해외여행", "05", "실손의료");

    /** 실손의료: 청약할 때 신용정보 조회 동의가 필요하다 (중복 가입 조회) */
    public static final String MEDICAL = "05";

    public static List<Field> fields(String insrClsCd) {
        return FIELDS.getOrDefault(insrClsCd, List.of());
    }

    public static String className(String insrClsCd) {
        return CLASS_NAMES.getOrDefault(insrClsCd, insrClsCd);
    }
}
