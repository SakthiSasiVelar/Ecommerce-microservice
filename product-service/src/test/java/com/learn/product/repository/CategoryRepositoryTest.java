package com.learn.product.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.learn.product.TestcontainersConfiguration;
import com.learn.product.config.JpaAuditingConfig;
import com.learn.product.entity.Category;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

// Use the real Postgres container instead of the default in-memory database
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class CategoryRepositoryTest {

    @Autowired
    private CategoryRepository categoryRepository;

    @Test
    void savingFillsAuditFields() {
        Category saved = categoryRepository.saveAndFlush(new Category("Toys", "Kids toys"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getCreatedBy()).isEqualTo("system");
    }

    @Test
    void nameCheckIgnoresCase() {
        categoryRepository.saveAndFlush(new Category("Garden", null));

        assertThat(categoryRepository.existsByNameIgnoreCase("GARDEN")).isTrue();
        assertThat(categoryRepository.existsByNameIgnoreCase("Kitchen")).isFalse();
    }

    @Test
    void nameCheckCanExcludeTheCategoryItself() {
        Category saved = categoryRepository.saveAndFlush(new Category("Music", null));

        assertThat(categoryRepository.existsByNameIgnoreCaseAndIdNot("Music", saved.getId())).isFalse();
    }

    // Proves the lower(name) index from V2 rejects names that differ only by case, even without the service check
    @Test
    void databaseRejectsNamesThatDifferOnlyByCase() {
        categoryRepository.saveAndFlush(new Category("Books", null));

        assertThatThrownBy(() -> categoryRepository.saveAndFlush(new Category("books", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
