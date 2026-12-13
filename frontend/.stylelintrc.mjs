export default {
  extends: ['stylelint-config-standard'],
  rules: {
    // BEM naming: block__element--modifier
    'selector-class-pattern': [
      '^[a-z][a-z0-9-]*(__[a-z0-9-]+)?(--[a-z0-9-]+)?$',
      { message: 'Use BEM class names (block__element--modifier)' },
    ],
  },
};
