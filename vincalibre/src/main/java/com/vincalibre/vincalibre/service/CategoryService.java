package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.dto.catalog.CategoryRequest;
import com.vincalibre.vincalibre.dto.catalog.CategoryResponse;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.Category;
import com.vincalibre.vincalibre.repository.CategoryRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public List<CategoryResponse> findAll() {
        return categoryRepository.findAll().stream()
                .map(CategoryResponse::from)
                .toList();
    }

    public CategoryResponse findById(Integer categoryId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        return CategoryResponse.from(category);
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String name = request.name().trim();
        if (categoryRepository.existsByName(name)) {
            throw new DuplicateResourceException("Category with name '" + name + "' already exists.");
        }
        String desc = request.description() != null && !request.description().isBlank()
                ? request.description().trim() : null;
        return CategoryResponse.from(categoryRepository.insert(name, desc));
    }

    @Transactional
    public CategoryResponse update(Integer categoryId, CategoryRequest request) {
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        String name = request.name().trim();
        if (categoryRepository.existsByNameAndIdNot(name, categoryId)) {
            throw new DuplicateResourceException("Category with name '" + name + "' already exists.");
        }
        String desc = request.description() != null && !request.description().isBlank()
                ? request.description().trim() : null;
        categoryRepository.update(categoryId, name, desc);
        return new CategoryResponse(categoryId, name, desc);
    }

    @Transactional
    public void delete(Integer categoryId) {
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        if (categoryRepository.isReferencedByBooks(categoryId)) {
            throw new BusinessRuleException("Cannot delete category because it is referenced by existing books.");
        }
        categoryRepository.deleteById(categoryId);
    }
}
