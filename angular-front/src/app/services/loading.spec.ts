import { TestBed } from '@angular/core/testing';
import { LoadingService } from './loading';

describe('LoadingService', () => {
  let service: LoadingService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(LoadingService);
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should expose loading state', () => {
    expect(service.isLoading()).toBe(false);
    service.setLoading(true);
    expect(service.isLoading()).toBe(true);
    service.setLoading(false);
    expect(service.isLoading()).toBe(false);
  });
});
