package com.ProjectReactorDemo.M20_AuthorService.error;

public class ResourceNotFoundException extends Exception {
    public ResourceNotFoundException(String resourceName, String identifier) {
        super("Resource: " + resourceName + " with id: " + identifier + " not found");
    }
}
