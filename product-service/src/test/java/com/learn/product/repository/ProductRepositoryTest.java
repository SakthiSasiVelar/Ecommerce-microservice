package com.learn.product.repository;

import static com.learn.product.repository.ProductSpecifications.inCategory;
import static com.learn.product.repository.ProductSpecifications.nameContains;
import static com.learn.product.repository.ProductSpecifications.priceAtLeast;
import static com.learn.product.repository.ProductSpecifications.priceAtMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.learn.product.TestcontainersConfiguration;
import com.learn.product.config.JpaAuditingConfig;
import com.learn.product.entity.Category;
import com.learn.product.entity.Product;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class ProductRepositoryTest {

    private static final Pageable FIRST_PAGE = PageRequest.of(0, 10);

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Category phones;

    @BeforeEach
    void createCategory() {
        phones = categoryRepository.save(new Category("Phones", null));
    }

    @Test
    void softDeletedProductIsHiddenFromQueries() {
        Product product = saveProduct("Old phone", "50.00");
        product.markDeleted();
        // Write the change and empty the persistence context, so the next reads really go to the database
        entityManager.flush();
        entityManager.clear();

        assertThat(productRepository.findById(product.getId())).isEmpty();
        assertThat(productRepository.findAll()).isEmpty();
        assertThat(productRepository.existsByCategoryIdIncludingDeleted(phones.getId())).isTrue();
    }

    @Test
    void allThreeSearchStylesFindTheSameProducts() {
        saveProduct("Budget phone", "99.00");
        saveProduct("Premium phone", "999.00");
        saveProduct("Phone case", "15.00");
        BigDecimal minPrice = new BigDecimal("50.00");
        BigDecimal maxPrice = new BigDecimal("500.00");

        List<String> derived = names(productRepository.findByNameContainingIgnoreCaseAndCategoryIdAndPriceBetween(
                "PHONE", phones.getId(), minPrice, maxPrice, FIRST_PAGE));
        List<String> jpql = names(productRepository.searchByNameCategoryAndPriceRange(
                "PHONE", phones.getId(), minPrice, maxPrice, FIRST_PAGE));
        List<String> specification = names(productRepository.findAll(Specification.allOf(
                nameContains("PHONE"), inCategory(phones.getId()), priceAtLeast(minPrice), priceAtMost(maxPrice)),
                FIRST_PAGE));

        assertThat(derived).containsExactly("Budget phone");
        assertThat(jpql).isEqualTo(derived);
        assertThat(specification).isEqualTo(derived);
    }

    @Test
    void specificationWithoutFiltersReturnsEveryProduct() {
        saveProduct("Phone", "10.00");
        saveProduct("Tablet", "20.00");

        Page<Product> page = productRepository.findAll(Specification.allOf(List.<Specification<Product>>of()), FIRST_PAGE);

        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    // Optimistic locking: a copy read before someone else's update must not overwrite it
    @Test
    void staleCopyCannotOverwriteANewerVersion() {
        Long id = saveProduct("Phone", "100.00").getId();
        entityManager.flush();
        entityManager.clear();

        Product staleCopy = productRepository.findById(id).orElseThrow();
        entityManager.detach(staleCopy);

        Product freshCopy = productRepository.findById(id).orElseThrow();
        freshCopy.changeStock(1);
        productRepository.saveAndFlush(freshCopy);

        staleCopy.changeStock(2);
        assertThat(freshCopy.getVersion()).isGreaterThan(staleCopy.getVersion());
        assertThatThrownBy(() -> productRepository.saveAndFlush(staleCopy))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    private Product saveProduct(String name, String price) {
        return productRepository.save(new Product(name, null, new BigDecimal(price), 10, phones));
    }

    private static List<String> names(Page<Product> page) {
        return page.map(Product::getName).getContent();
    }
}
