package io.quarkiverse.openapi.generator.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;

import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.core.MediaType;

import org.acme.openapi.api.DoNotGeneratePartFilenameApi;
import org.acme.openapi.api.DoNotUseFieldNameInPartFilenameApi;
import org.acme.openapi.api.GeneratePartFilenameApi;
import org.acme.openapi.api.GlobalGeneratePartFilenameApi;
import org.acme.openapi.api.PartFilenameValueApi;
import org.jboss.resteasy.reactive.PartFilename;
import org.jboss.resteasy.reactive.PartType;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class PartFilenameTest {

    private static final String PROFILE_IMAGE = "profileImage";

    @Test
    void testGlobalGeneratePartFilename() throws NoSuchFieldException {
        var field = getProfileImageField(
                GlobalGeneratePartFilenameApi.PostUserProfileDataMultipartForm.class);

        testOtherAnnotations(field);
        testPartFilenameAnnotation(field, false, null);
    }

    @Test
    void testDoNotGeneratePartFilename() throws NoSuchFieldException {
        var field = getProfileImageField(
                DoNotGeneratePartFilenameApi.PostUserProfileDataMultipartForm.class);

        testOtherAnnotations(field);
        testPartFilenameAnnotation(field, false, null);
    }

    @Test
    void testGeneratePartFilename() throws NoSuchFieldException {
        var field = getProfileImageField(
                GeneratePartFilenameApi.PostUserProfileDataMultipartForm.class);

        testOtherAnnotations(field);
        testPartFilenameAnnotation(field, true, PROFILE_IMAGE + "File");
    }

    @Test
    void testPartFilenameValue() throws NoSuchFieldException {
        var field = getProfileImageField(
                PartFilenameValueApi.PostUserProfileDataMultipartForm.class);

        testOtherAnnotations(field);
        testPartFilenameAnnotation(field, true, PROFILE_IMAGE + ".pdf");
    }

    @Test
    void testDoNotUseFieldNameInPartFilename() throws NoSuchFieldException {
        var field = getProfileImageField(
                DoNotUseFieldNameInPartFilenameApi.PostUserProfileDataMultipartForm.class);

        testOtherAnnotations(field);
        testPartFilenameAnnotation(field, true, "test.pdf");
    }

    private Field getProfileImageField(Class<?> clazz) throws NoSuchFieldException {
        return clazz.getField(PROFILE_IMAGE);
    }

    private void testOtherAnnotations(Field field) {
        var formParam = field.getAnnotation(FormParam.class);
        assertNotNull(formParam);
        assertEquals(PROFILE_IMAGE, formParam.value());

        var partType = field.getAnnotation(PartType.class);
        assertNotNull(partType);
        assertEquals(MediaType.APPLICATION_OCTET_STREAM, partType.value());
    }

    private void testPartFilenameAnnotation(Field field, boolean present, String value) {
        var partFilename = field.getAnnotation(PartFilename.class);
        if (present) {
            assertNotNull(partFilename);
            if (value != null) {
                assertEquals(value, partFilename.value());
            }
        } else {
            assertNull(partFilename);
        }
    }
}
