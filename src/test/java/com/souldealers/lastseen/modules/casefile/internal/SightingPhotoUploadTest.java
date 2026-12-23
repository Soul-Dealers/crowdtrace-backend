package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.internal.files.StorageKey;
import com.souldealers.lastseen.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.lastseen.modules.casefile.internal.storage.FileStorage;
import com.souldealers.lastseen.modules.casefile.internal.storage.StoredObject;
import com.souldealers.lastseen.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Import(SightingPhotoUploadTest.StorageConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SightingPhotoUploadTest extends CasePostgresTestSupport {
    private static final String PATH = "/api/user/case-files";
    private static final String SECRET = "LAT-5.6037-LON-0.1870-PIXEL9";
    private static final List<byte[]> STORED = new CopyOnWriteArrayList<>();

    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwt;
    @Autowired private UserDetailsService users;
    private long userId;
    private String token;

    @BeforeEach
    void signedInUser() {
        STORED.clear();
        String email = "sighting-photo-" + UUID.randomUUID() + "@example.com";
        userId = user(email);
        token = jwt.generateToken(users.loadUserByUsername(email));
    }

    @Test
    void uploadsAJpegAsAPrivateSightingPhotoWithoutMetadata() throws Exception {
        mvc.perform(upload(jpegWithGps(), "SIGHTING_PHOTO").header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.purpose").value("SIGHTING_PHOTO"))
                .andExpect(jsonPath("$.data.visibility").value("PRIVATE"));

        assertThat(STORED).singleElement().satisfies(bytes -> {
            assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain(SECRET).doesNotContain("Exif");
            assertThat(ImageIO.read(new java.io.ByteArrayInputStream(bytes))).isNotNull();
        });
    }

    @Test
    void verificationEvidenceIsPrivateTakesAPdfAndStripsPhotos() throws Exception {
        mvc.perform(upload(jpegWithGps(), "VERIFICATION_EVIDENCE").header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.visibility").value("PRIVATE"));
        mvc.perform(upload("%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.US_ASCII), "VERIFICATION_EVIDENCE")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.contentType").value("application/pdf"));

        assertThat(new String(STORED.getFirst(), StandardCharsets.ISO_8859_1)).doesNotContain(SECRET);
    }

    @Test
    void refusesAPdfAsASightingPhoto() throws Exception {
        mvc.perform(upload("%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.US_ASCII), "SIGHTING_PHOTO")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publicPhotoEndpointRefusesSightingPhotos() throws Exception {
        long caseId = jdbc.queryForObject("""
                INSERT INTO cases (reporter_id, full_name, age, gender, last_seen_date, region, last_seen_location,
                    physical_description, clothing, circumstances, public_contact_number, review_status, case_status,
                    approved_at, submitted_at, created_at, updated_at, version)
                VALUES (?, 'Kofi Mensah', 30, 'MALE', DATE '2026-09-30', 'GREATER_ACCRA', 'Madina', 'Slim',
                    'Blue shirt', 'Did not return', '+233200000000', 'APPROVED', 'MISSING', now(), now(), now(),
                    now(), 0) RETURNING id
                """, Long.class, userId);
        long fileId = jdbc.queryForObject("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, uploaded_at, attached_at)
                VALUES (?, ?, 'SIGHTING_PHOTO', 'PRIVATE', ?, 'image/jpeg', 20, ?, now(), now()) RETURNING id
                """, Long.class, caseId, userId, "sightings/" + UUID.randomUUID(), "a".repeat(64));

        mvc.perform(get("/api/public/cases/{c}/photos/{f}", caseId, fileId)).andExpect(status().isNotFound());
    }

    private static byte[] jpegWithGps() throws IOException {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16, 8, BufferedImage.TYPE_INT_RGB), "jpg", plain);
        byte[] image = plain.toByteArray();
        byte[] tiff = {
                'I', 'I', 42, 0, 8, 0, 0, 0,
                2, 0,
                0x12, 0x01, 3, 0, 1, 0, 0, 0, 1, 0, 0, 0,
                0x25, (byte) 0x88, 4, 0, 1, 0, 0, 0, 38, 0, 0, 0,
                0, 0, 0, 0,
                1, 0,
                1, 0, 2, 0, 2, 0, 0, 0, 'N', 0, 0, 0,
                0, 0, 0, 0};
        ByteArrayOutputStream exifBytes = new ByteArrayOutputStream();
        exifBytes.write("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1));
        exifBytes.write(tiff);
        exifBytes.write(SECRET.getBytes(StandardCharsets.ISO_8859_1));
        byte[] exif = exifBytes.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int afterApp0 = 4 + ((image[4] & 0xFF) << 8 | image[5] & 0xFF);
        out.write(image, 0, afterApp0);
        out.write(0xFF);
        out.write(0xE1);
        out.write((exif.length + 2) >> 8);
        out.write((exif.length + 2) & 0xFF);
        out.write(exif);
        out.write(image, afterApp0, image.length - afterApp0);
        return out.toByteArray();
    }

    private static org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder upload(
            byte[] content, String purpose) {
        return multipart(PATH).file(new MockMultipartFile("file", "x", "application/octet-stream", content))
                .param("purpose", purpose);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class StorageConfiguration {
        @Bean FileStorage capturingStorage() {
            return new FileStorage() {
                public void put(StoredObject metadata, Path content) throws IOException {
                    STORED.add(Files.readAllBytes(content));
                }
                public void delete(StorageKey key) {}
            };
        }
    }
}
