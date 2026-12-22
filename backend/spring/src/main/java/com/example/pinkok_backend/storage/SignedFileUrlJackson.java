package com.example.pinkok_backend.storage;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * 응답·요청 JSON 의 버킷 주소를 한 곳에서 바꾼다. DTO 마다 서명 코드를 넣지 않으려는 것이다.
 *
 * <ul>
 *   <li>내보낼 때: 우리 버킷의 서명 없는 주소로 시작하는 문자열에만 서명을 붙인다.</li>
 *   <li>받을 때: 우리 버킷의 서명 주소면 서명을 뗀다.</li>
 * </ul>
 * 그 밖의 문자열(장소 이름, 외부 링크 등)은 그대로 지나간다. 서버가 DB 에 JSON 으로 남기는 값(AI 추출 결과 등)에는
 * 버킷 주소가 들어가지 않으므로 서명 주소가 저장될 일은 없다.
 */
final class SignedFileUrlJackson {

    private SignedFileUrlJackson() {
    }

    static SimpleModule module(SignedFileUrls urls) {
        SimpleModule module = new SimpleModule("SignedFileUrls");
        module.addSerializer(String.class, new Serializer(urls));
        module.addDeserializer(String.class, new Deserializer(urls));
        return module;
    }

    static final class Serializer extends ValueSerializer<String> {
        private final SignedFileUrls urls;

        Serializer(SignedFileUrls urls) {
            this.urls = urls;
        }

        @Override
        public void serialize(String value, JsonGenerator gen, SerializationContext ctxt) {
            gen.writeString(urls.toView(value));
        }
    }

    static final class Deserializer extends StringDeserializer {
        private final SignedFileUrls urls;

        Deserializer(SignedFileUrls urls) {
            this.urls = urls;
        }

        @Override
        public String deserialize(JsonParser p, DeserializationContext ctxt) {
            return urls.toStored(super.deserialize(p, ctxt));
        }
    }
}
