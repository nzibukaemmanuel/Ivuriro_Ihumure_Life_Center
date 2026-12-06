// Sets light or dark before the first paint so there is no flash. Kept as a file (not inline) so the
// content-security policy can forbid inline scripts.
(function () {
  try {
    var t = localStorage.getItem('ihumure.theme');
    if (t !== 'light' && t !== 'dark') t = matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', t);
  } catch (e) {}
})();
