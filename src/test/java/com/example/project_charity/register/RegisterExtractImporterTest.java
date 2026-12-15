package com.example.project_charity.register;

import com.example.project_charity.charitycommission.CharitySearchResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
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

    @Autowired
    private JdbcTemplate jdbc;


    @Test
    void keepsOnlyRegisteredMainCharities() throws IOException {
        assertThat(importer.importFrom(fixtureZip())).isEqualTo(2);

        assertThat(store.findAll()).contains(
                new RegisterCharity(202918, "OXFAM", 339_366_904L),
                new RegisterCharity(1089464, "CANCER RESEARCH UK", null));
        // New charities have no login yet and nothing raised
        Map<String, Object> oxfam = jdbc.queryForMap("SELECT auth0_id, points FROM charities WHERE charity_number = 202918");
        assertThat(oxfam.get("auth0_id")).isNull();
        assertThat(oxfam.get("points")).isEqualTo(0);
    }

    @Test
    void reimportUpdatesRowsInPlaceKeepingIdLoginAndRaisedPence() throws IOException {
        // Oxfam may already be there (a curated pie uses it, R__curated_pies.sql), so this sets the row up either way
        Long id = jdbc.queryForObject("INSERT INTO charities (auth0_id, name, charity_number, latest_income, points) "
                + "VALUES ('auth0|oxfam', 'Old Oxfam Name', 202918, 1, 450) "
                + "ON CONFLICT (charity_number) DO UPDATE SET auth0_id = EXCLUDED.auth0_id, name = EXCLUDED.name, "
                + "latest_income = EXCLUDED.latest_income, points = EXCLUDED.points RETURNING id", Long.class);

        importer.importFrom(fixtureZip());
        importer.importFrom(fixtureZip());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM charities WHERE charity_number IN (202918, 1089464)",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForMap("SELECT id, auth0_id, name, latest_income, points FROM charities "
                + "WHERE charity_number = 202918"))
                .containsEntry("id", id)
                .containsEntry("auth0_id", "auth0|oxfam")
                .containsEntry("name", "OXFAM")
                .containsEntry("latest_income", 339_366_904L)
                .containsEntry("points", 450);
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
