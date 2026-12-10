// Keep the same filters, permissions and actions when a table becomes a list of records.
const compactRecordViewport = '(max-width: 768px), (max-height: 500px) and (pointer: coarse)';
window.adminRecordView = {
    data() {
        return {compactRecords: window.matchMedia(compactRecordViewport).matches, inspectedRecord: null, listError: false, listRequest: 0};
    },
    mounted() {
        this._recordWidth = window.matchMedia(compactRecordViewport);
        this._updateRecordWidth = event => {
            this.compactRecords = event.matches;
            if (event.matches) this.inspectedRecord = null;
        };
        this._recordWidth.addListener(this._updateRecordWidth);
    },
    beforeDestroy() {
        this._recordWidth.removeListener(this._updateRecordWidth);
        clearTimeout(this.searchTimer);
    },
    methods: {
        async fetchRecordPage(url, field) {
            const version = ++this.listRequest;
            this.listError = false;
            this.loading = true;
            try {
                const response = await managedFetch(url);
                const result = await response.json();
                if (version !== this.listRequest) return;
                if (!response.ok || result.code !== 200 || !Array.isArray(result.data?.records)) throw new Error('列表加载失败');
                this[field] = result.data.records;
                this.total = result.data.total;
            } catch (error) {
                if (version === this.listRequest) this.listError = true;
            } finally {
                if (version === this.listRequest) this.loading = false;
            }
        }
    }
};
