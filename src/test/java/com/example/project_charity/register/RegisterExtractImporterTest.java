package com.example.project_charity.register;

import com.example.project_charity.charitycommission.CharitySearchResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against the real project-charity-test Postgres database; each test is rolled back. */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({RegisterCharityStore.class, RegisterExtractImporter.class, CharityNameIndex.class})
class RegisterExtractImporterTest {

    @Autowired
    private RegisterExtractImporter importer;

    @Autowired
    private RegisterCharityStore store;

    @Autowired
    private CharityNameIndex index;

    @Test
    void keepsOnlyRegisteredMainCharities() throws IOException {
        assertThat(importer.importFrom(fixtureZip())).isEqualTo(2);

        assertThat(store.findAll()).containsExactlyInAnyOrder(
                new RegisterCharity(202918, "OXFAM", 339_366_904L),
                new RegisterCharity(1089464, "CANCER RESEARCH UK", null));
    }

    @Test
    void reimportReplacesRatherThanDuplicates() throws IOException {
        importer.importFrom(fixtureZip());
        importer.importFrom(fixtureZip());

        assertThat(store.findAll()).hasSize(2);
    }

    @Test
    void importLoadsTheSearchIndex() throws IOException {
        importer.importFrom(fixtureZip());

        assertThat(index.search("ofxam", 10)).extracting(CharitySearchResult::name).containsExactly("OXFAM");
    }

    @Test
    void zipWithoutJsonIsRejected() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("readme.txt"));
            zip.write("nothing here".getBytes());
        }

        assertThatThrownBy(() -> importer.importFrom(new ByteArrayInputStream(bytes.toByteArray())))
                .isInstanceOf(IOException.class);
    }

    private static InputStream fixtureZip() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes);
             InputStream json = RegisterExtractImporterTest.class
                     .getResourceAsStream("/registerextract/publicextract.charity.json")) {
            zip.putNextEntry(new ZipEntry("publicextract.charity.json"));
            json.transferTo(zip);
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
