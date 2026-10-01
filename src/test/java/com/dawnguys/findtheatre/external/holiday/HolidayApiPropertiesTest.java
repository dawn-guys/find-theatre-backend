package com.dawnguys.findtheatre.external.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HolidayApiPropertiesTest {

    @Test
    void Encoding_키는_한_번_풀어서_쓴다() {
        assertThat(new HolidayApiProperties("", "ab%2Bc%2Fd%3D%3D").decodedServiceKey()).isEqualTo("ab+c/d==");
    }

    @Test
    void Decoding_키는_그대로_쓴다() {
        // '+'를 공백으로 바꾸면 인증키가 틀어진다.
        assertThat(new HolidayApiProperties("", "ab+c/d==").decodedServiceKey()).isEqualTo("ab+c/d==");
    }
}
